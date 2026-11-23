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

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.PostConstruct;

import org.onebusaway.gtfs.model.AgencyAndId;
import org.onebusaway.nyc.util.configuration.ConfigurationService;
import org.onebusaway.transit_data.model.trips.CancelledTripBean;
import org.onebusaway.transit_data_federation.services.CancelledTripService;
import org.onebusaway.util.AgencyAndIdLibrary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import com.google.transit.realtime.GtfsRealtime.FeedEntity;
import com.google.transit.realtime.GtfsRealtime.FeedHeader.Incrementality;
import com.google.transit.realtime.GtfsRealtime.FeedMessage;
import com.google.transit.realtime.GtfsRealtime.TripDescriptor;
import com.google.transit.realtime.GtfsRealtime.TripUpdate;

/**
 * Feeds the TDS cancelled-trip service from the predictions queue, in place of the CAPI poller. The
 * predictions engine publishes FULL_DATASET messages of bare CANCELED trip updates (no vehicle, no stop
 * times), each the whole cancelled set, so each one, empty included, replaces the service's map. With
 * no message for 90 seconds the set is cleared, so a stopped producer cannot leave trips cancelled. The inference engine's own cancelled-trip cache is deliberately not fed:
 * inference must keep matching buses to a cancelled trip, which is how the predictions engine sees a
 * bus show up for it. While tds.enableCapi is true the CAPI poller owns the set and this does nothing.
 */
public class PredictionCancelledTripsSource {

	private static final Logger _log = LoggerFactory.getLogger(PredictionCancelledTripsSource.class);

	static final long TTL_MS = 90_000;
	static final long EXPIRY_CHECK_MS = 15_000;
	static final String CAPI_ENABLED_KEY = "tds.enableCapi";

	private CancelledTripService _cancelledTripService;
	private ConfigurationService _configurationService;
	private ThreadPoolTaskScheduler _taskScheduler;

	private long _lastUpdateMs = 0;
	private int _size = 0;

	@Autowired
	public void setCancelledTripService(CancelledTripService cancelledTripService) {
		_cancelledTripService = cancelledTripService;
	}

	@Autowired
	public void setConfigurationService(ConfigurationService configurationService) {
		_configurationService = configurationService;
	}

	@Autowired
	public void setTaskScheduler(ThreadPoolTaskScheduler taskScheduler) {
		_taskScheduler = taskScheduler;
	}

	@PostConstruct
	public void start() {
		_taskScheduler.scheduleWithFixedDelay(() -> expireIfStale(System.currentTimeMillis()), EXPIRY_CHECK_MS);
		_log.info("cancelled trips from the predictions queue: "
				+ (capiEnabled() ? "standing by while " + CAPI_ENABLED_KEY + " is true" : "active"));
	}

	/**
	 * True for the cancelled-set messages, the only ones the engine marks FULL_DATASET. The field must
	 * be set: unset, it also reads as FULL_DATASET (the protobuf default).
	 */
	public static boolean isCancellationMessage(FeedMessage message) {
		return message.getHeader().hasIncrementality()
				&& message.getHeader().getIncrementality() == Incrementality.FULL_DATASET;
	}

	/** Replaces the cancelled set with the message's CANCELED trip updates. */
	public synchronized void update(FeedMessage message, long nowMs) {
		if (capiEnabled()) {
			return; // CAPI owns the set; two writers would overwrite each other's map
		}
		// concurrent: the service keeps this map as its live set and reads it from other threads
		Map<AgencyAndId, CancelledTripBean> map = new ConcurrentHashMap<>();
		for (FeedEntity entity : message.getEntityList()) {
			TripUpdate tu = entity.getTripUpdate(); // none: the default, SCHEDULED, is skipped below
			TripDescriptor trip = tu.getTrip();
			if (trip.getScheduleRelationship() != TripDescriptor.ScheduleRelationship.CANCELED || trip.getTripId().isEmpty()) {
				continue;
			}
			try {
				CancelledTripBean bean = new CancelledTripBean();
				bean.setTrip(trip.getTripId());
				if (trip.hasRouteId()) {
					bean.setRouteId(trip.getRouteId());
				}
				if (trip.hasStartDate()) {
					// GTFS-RT yyyyMMdd to the bean's yyyy-MM-dd
					bean.setServiceDate(LocalDate.parse(trip.getStartDate(), DateTimeFormatter.BASIC_ISO_DATE).toString());
				}
				// when the message was built, not when the trip was first cancelled
				bean.setTimestamp(tu.hasTimestamp() ? tu.getTimestamp() * 1000L : nowMs);
				map.put(AgencyAndIdLibrary.convertFromString(trip.getTripId()), bean);
			} catch (RuntimeException e) {
				// an id without its agency, or an unreadable start_date: skip the trip, keep the rest
				_log.warn("cancelled trip " + trip.getTripId() + " skipped: " + e.getMessage());
			}
		}
		_cancelledTripService.updateCancelledTrips(map);
		_lastUpdateMs = nowMs;
		if (map.size() != _size) {
			_log.info("cancelled trips: " + map.size() + " (was " + _size + ")");
		}
		_size = map.size();
	}

	/** Drops the set when the producer has been silent longer than the TTL. */
	public synchronized void expireIfStale(long nowMs) {
		if (_size > 0 && !capiEnabled() && nowMs - _lastUpdateMs > TTL_MS) {
			_log.warn("no cancellation message for " + (nowMs - _lastUpdateMs) / 1000 + " s: dropping " + _size + " cancelled trips");
			_cancelledTripService.updateCancelledTrips(new ConcurrentHashMap<>());
			_size = 0;
		}
	}

	/** True while the CAPI poller (CancelledTripHttpListenerTask) owns the set. */
	boolean capiEnabled() {
		return _configurationService.getConfigurationValueAsBoolean(CAPI_ENABLED_KEY, Boolean.FALSE);
	}
}
