/**
 * Copyright (C) 2011 Metropolitan Transportation Authority
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.onebusaway.nyc.transit_data_federation.impl.predictions;

import java.util.*;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import org.onebusaway.container.refresh.Refreshable;
import org.onebusaway.gtfs.model.AgencyAndId;
import org.onebusaway.nyc.transit_data_federation.impl.queue.TimeQueueListenerTask;
import org.onebusaway.nyc.transit_data_federation.services.predictions.PredictionIntegrationService;
import org.onebusaway.nyc.util.configuration.ConfigurationService;
import org.onebusaway.realtime.api.TimepointPredictionRecord;
import org.onebusaway.transit_data.model.ListBean;
import org.onebusaway.transit_data.model.TripStopTimeBean;
import org.onebusaway.transit_data.model.TripStopTimesBean;
import org.onebusaway.transit_data.model.trips.TripDetailsBean;
import org.onebusaway.transit_data.model.trips.TripDetailsInclusionBean;
import org.onebusaway.transit_data.model.trips.TripDetailsQueryBean;
import org.onebusaway.transit_data.model.trips.TripStatusBean;
import org.onebusaway.transit_data.services.TransitDataService;
import org.onebusaway.util.AgencyAndIdLibrary;


import com.google.transit.realtime.GtfsRealtime;
import com.google.transit.realtime.GtfsRealtime.FeedMessage;
import com.google.transit.realtime.GtfsRealtime.TripUpdate;
import com.google.transit.realtime.GtfsRealtime.TripUpdate.StopTimeUpdate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

/**
 * Listen for (queue), cache, and return time predictions.
 * @author sheldonabrown
 *
 */
public class QueuePredictionIntegrationServiceImpl extends
		TimeQueueListenerTask implements PredictionIntegrationService {

	private static final int DEFAULT_CACHE_TIMEOUT = 2 * 60; // seconds
	private static final String CACHE_TIMEOUT_KEY = "tds.prediction.expiry";
	private static final String PREDICTION_AGE_LIMT = "display.predictionAgeLimit";
	private static final String CHECK_PREDICTION_AGE = "display.checkPredictionAge";
	private static final String CHECK_PREDICTION_LATENCY = "display.checkPredictionLatency";
	private static final String DEFAULT_FALSE = "false";


	@Autowired
	@Qualifier("nycTransitDataServiceImpl")
	private TransitDataService _transitDataService;

	@Autowired
	private ConfigurationService _configurationService;

	private PredictionCancelledTripsSource _cancelledTripsSource;

	@Autowired(required = false)
	public void setCancelledTripsSource(PredictionCancelledTripsSource source) {
		_cancelledTripsSource = source;
	}


	private Cache<String, Map<String, TimepointPredictionRecord>> _predictionsByStopIdCache = null;
	private Cache<String, Collection<TimepointPredictionRecord>> _predictionsCache = null;

	private Boolean _checkPredictionAge;
	private Boolean _checkPredictionLatency;
	private Integer _predictionAgeLimit = 300;
	private int predictionRecordCount = 0;
	private int predictionRecordCountInterval = 2000;
	private long predictionRecordAverageLatency = 0;
	private Long _serviceTime = null; // leave empty for now, set for tests

	public void setCheckPredictionAge(Boolean checkAge) {
		_checkPredictionAge = checkAge;
	}

	private synchronized Cache<String, Map<String, TimepointPredictionRecord>> getPredictionsByStopIdCache() {
		if (_predictionsByStopIdCache == null) {

			int timeout = _configurationService.getConfigurationValueAsInteger(CACHE_TIMEOUT_KEY, DEFAULT_CACHE_TIMEOUT);
			_log.info("creating initial prediction by stop id cache with timeout " + timeout + "...");
			_predictionsByStopIdCache = CacheBuilder.newBuilder()
					.expireAfterWrite(timeout, TimeUnit.SECONDS)
					.build();
			_log.info("done");
		}
		return _predictionsByStopIdCache;
	}

	private synchronized Cache<String, Collection<TimepointPredictionRecord>> getPredictionsCache() {
		if (_predictionsCache == null) {

			int timeout = _configurationService.getConfigurationValueAsInteger(CACHE_TIMEOUT_KEY, DEFAULT_CACHE_TIMEOUT);
			_log.info("creating initial prediction cache with timeout " + timeout + "...");
			_predictionsCache = CacheBuilder.newBuilder()
					.expireAfterWrite(timeout, TimeUnit.SECONDS)
					.build();
			_log.info("done");
		}
		return _predictionsCache;
	}

	@Refreshable(dependsOn = { CHECK_PREDICTION_LATENCY,CHECK_PREDICTION_AGE, PREDICTION_AGE_LIMT })
	private synchronized void refreshConfig() {
		_checkPredictionAge = Boolean.parseBoolean(_configurationService
				.getConfigurationValueAsString(CHECK_PREDICTION_AGE,
						DEFAULT_FALSE));
		_checkPredictionLatency = Boolean.parseBoolean(_configurationService
				.getConfigurationValueAsString(CHECK_PREDICTION_LATENCY,
						DEFAULT_FALSE));
		_predictionAgeLimit = Integer.parseInt(_configurationService
				.getConfigurationValueAsString(PREDICTION_AGE_LIMT, "300"));
	}

	@Refreshable(dependsOn = {CACHE_TIMEOUT_KEY})
	private synchronized void refreshCache() {
		if (_predictionsByStopIdCache == null) return; // nothing to do
		int timeout = _configurationService.getConfigurationValueAsInteger(CACHE_TIMEOUT_KEY, DEFAULT_CACHE_TIMEOUT);
		_log.info("rebuilding prediction cache with " + _predictionsByStopIdCache.size() + " entries after refresh with timeout=" + timeout + "...");
		ConcurrentMap<String, Map<String, TimepointPredictionRecord>> map = _predictionsByStopIdCache.asMap();
		_predictionsByStopIdCache = CacheBuilder.newBuilder()
				.expireAfterWrite(timeout, TimeUnit.SECONDS)
				.build();
		for (Entry<String, Map<String, TimepointPredictionRecord>> entry : map.entrySet()) {
			_predictionsByStopIdCache.put(entry.getKey(), entry.getValue());
		}
		_log.info("done");
	}

	@Override
	public void processResult(FeedMessage message) {
		if (enableCheckPredictionAge()) {
			logPredictionLatency(message);
		}
		if (enableCheckPredictionAge() &&
				isPredictionRecordPastAgeLimit(message)) {
			// Drop old messages
			return;
		}

		// a FULL_DATASET message is the engine's cancelled-trip set, not predictions
		if (PredictionCancelledTripsSource.isCancellationMessage(message)) {
			if (_cancelledTripsSource != null) {
				_cancelledTripsSource.update(message, System.currentTimeMillis());
			}
			return;
		}

		String tripId = null;
		String vehicleId = null;
		Map<String, Long> stopTimeMap = new HashMap<String, Long>();

		// convert FeedMessage to TimepointPredictionRecord
		for (GtfsRealtime.FeedEntity entity : message.getEntityList()) {

			Collection<TimepointPredictionRecord> predictionRecords = new ArrayList<TimepointPredictionRecord>();
			Map<String, TimepointPredictionRecord> predictionRecordsByStopId = new LinkedHashMap<>();

			TripUpdate tu = entity.getTripUpdate();
			if (!tu.getVehicle().getId().equals(vehicleId)
					|| !tu.getTrip().getTripId().equals(tripId)) {
				stopTimeMap = loadScheduledTimes(tu.getVehicle().getId(), tu.getTrip().getTripId());
			}
			tripId = tu.getTrip().getTripId();
			vehicleId = tu.getVehicle().getId();

			for (StopTimeUpdate stu : tu.getStopTimeUpdateList()) {
				TimepointPredictionRecord tpr = new TimepointPredictionRecord();
				// this validates the Agency_StopID convention
				tpr.setTimepointId(AgencyAndIdLibrary.convertFromString(stu.getStopId()));
				if (stu.getScheduleRelationship() == StopTimeUpdate.ScheduleRelationship.SKIPPED) {
					// leave the record's times at -1 ("unknown"): the unset protobuf fields would read as 0, a 1970 time
					tpr.setScheduleRealtionship(TimepointPredictionRecord.ScheduleRelationship.SKIPPED.getValue());
				} else {
					tpr.setTimepointPredictedArrivalTime(stu.getArrival().getTime());
					tpr.setTimepointPredictedDepartureTime(stu.getDeparture().getTime());
				}
				tpr.setStopSequence(stu.getStopSequence()); // gtfs stop sequence
				Long scheduledTime = stopTimeMap.get(stu.getStopId());

				if (scheduledTime != null) {
					tpr.setTimepointScheduledTime(scheduledTime);
					predictionRecords.add(tpr);
					predictionRecordsByStopId.put(stu.getStopId(), tpr);
				}
			}

			if (vehicleId != null) {
				// place in cache if we were able to extract a vehicle id
				getPredictionsCache().put(hash(vehicleId, tripId), predictionRecords);
				getPredictionsByStopIdCache().put(hash(vehicleId, tripId), predictionRecordsByStopId);
			}

		}
	}

	private String hash(String vehicleId, String tripId) {
		return vehicleId + "-" + tripId;
	}

	private Map<String, Long> loadScheduledTimes(String vehicleId, String tripId) {
		Map<String, Long> map = new HashMap<String, Long>();
		TripDetailsQueryBean tqb = new TripDetailsQueryBean();
		tqb.setTripId(tripId);
		tqb.setTime(getTime());
		tqb.setVehicleId(vehicleId);
		tqb.setInclusion(new TripDetailsInclusionBean(false, true, true));
		ListBean<TripDetailsBean> tripDetails = _transitDataService.getTripDetails(tqb);
		Long serviceDate = null;
		if (tripDetails != null
				&& tripDetails.getList() != null
				&& !tripDetails.getList().isEmpty()
				&& tripDetails.getList().get(0).getStatus() != null) {
			serviceDate = tripDetails.getList().get(0).getStatus().getServiceDate();
		} else {
			// TDS doesn't know of trip status, no need to store prediction
			_log.debug("no trip found for " + vehicleId + ":" + tripId + " at time=" + new Date(getTime()));
			return map;
		}
		assert(tripDetails.getList().size() == 1);
		TripStopTimesBean schedule = tripDetails.getList().get(0).getSchedule();

		for (TripStopTimeBean stopTime : schedule.getStopTimes()) {

			map.put(stopTime.getStop().getId(),
					serviceDate + stopTime.getArrivalTime() * 1000);
		}

		return map;
	}

	public void setTime(Long time) {
		_serviceTime = time;
	}

	public long getTime() {
		if (_serviceTime != null) {
			return _serviceTime;
		}
		return System.currentTimeMillis();
	}
	@Override
	public void updatePredictionsForVehicle(AgencyAndId vehicleId) {
		// no op, messages come in from queue
	}

	@Override
	public Collection<TimepointPredictionRecord> getPredictionsForTrip(
			TripStatusBean tripStatus) {
		return getPredictionsCache().getIfPresent(hash(tripStatus.getVehicleId(), tripStatus.getActiveTrip().getId()));
	}

	@Override
	public Map<String, TimepointPredictionRecord> getPredictionsForTripByStopId(
			TripStatusBean tripStatus) {
		return getPredictionsByStopIdCache().getIfPresent(hash(tripStatus.getVehicleId(), tripStatus.getActiveTrip().getId()));
	}

	@Override
	public Collection<TimepointPredictionRecord> getPredictionRecordsForVehicleAndTrip(
			String vehicleId, String tripId) {
			return getPredictionsCache().getIfPresent(hash(vehicleId, tripId));
	}

	@Override
	public Map<String, TimepointPredictionRecord> getPredictionRecordsForVehicleAndTripByStopId(
			String vehicleId, String tripId) {
		return getPredictionsByStopIdCache().getIfPresent(hash(vehicleId, tripId));
	}

	@Override
	public boolean isEnabled() {
		return getStatus().equals(Status.ENABLED) || getStatus().equals(Status.TESTING);
	}

	public void destroy() {
		super.destroy();
		_log.warn("destroy called!");
	}
	private boolean enableCheckPredictionLatency() {
		if (_checkPredictionLatency == null) {
            refreshConfig();
		}
		return _checkPredictionLatency;
	}

	private void logPredictionLatency(FeedMessage message){
		long currentTime = System.currentTimeMillis();
		Long messageTimeStamp = message.getHeader().getTimestamp();
		if (messageTimeStamp != null && messageTimeStamp > 0) {
			predictionRecordCount++;
			predictionRecordAverageLatency += (currentTime - messageTimeStamp);
			if (predictionRecordCount >= predictionRecordCountInterval) {
				String avgPredictionRecordLatencyAsText = getHumanReadableElapsedTime(predictionRecordAverageLatency
						/ predictionRecordCountInterval);
				_log.info("Average predictions message latency for predictions is: "
						+ avgPredictionRecordLatencyAsText);
				predictionRecordCount = 0;
				predictionRecordAverageLatency = (long) 0;
			}
		}
	}

	private String getHumanReadableElapsedTime(long timestamp) {
		return String.format(
				"%02d min, %02d sec",
				TimeUnit.MILLISECONDS.toMinutes(timestamp),
				TimeUnit.MILLISECONDS.toSeconds(timestamp)
						- TimeUnit.MINUTES.toSeconds(TimeUnit.MILLISECONDS
						.toMinutes(timestamp)));
	}

	private boolean enableCheckPredictionAge() {
		if (_checkPredictionAge == null) {
			refreshConfig();
		}
		return _checkPredictionAge;
	}

	private boolean isPredictionRecordPastAgeLimit(FeedMessage message){
		long difference = computeTimeDifference(message.getHeader().getTimestamp());
		if (difference > _predictionAgeLimit) {
			for(GtfsRealtime.FeedEntity feedEntity : message.getEntityList()){
				if(feedEntity.hasTripUpdate()){
					TripUpdate tripUpdate = feedEntity.getTripUpdate();
					String tripId = tripUpdate.hasTrip() ? tripUpdate.getTrip().getTripId() : null;
					String routeId = tripUpdate.hasTrip() ? tripUpdate.getTrip().getRouteId() : null;
					String vehicleId = tripUpdate.hasVehicle() ? tripUpdate.getVehicle().getId() : null;
					_log.warn("Prediction record timestamp is {} sec old and is past the age limit of {} sec. " +
									"Prediction Trip Update with trip {} on route {} and vehicle {} discarded.",
							difference, _predictionAgeLimit, tripId, routeId, vehicleId);

				}
			}
			return true;
		}
		return false;
	}



	protected long computeTimeDifference(long timestamp) {
		return (System.currentTimeMillis() - timestamp) / 1000; // output in seconds
	}

	public void setTransitDataService(TransitDataService transitDataService) {
		_transitDataService = transitDataService;
	}

	public void setConfigurationService(ConfigurationService configurationService) {
		_configurationService = configurationService;
	}

	// for testing
	void setPredictionsByStopIdCache(Cache<String, Map<String, TimepointPredictionRecord>> cache) {
		_predictionsByStopIdCache = cache;
	}

	void setPredictionsCache(Cache<String, Collection<TimepointPredictionRecord>> cache) {
		_predictionsCache = cache;
	}

}
