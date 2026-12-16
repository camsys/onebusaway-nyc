/**
 * Copyright (C) 2017 Cambridge Systematics, Inc.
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
package org.onebusaway.nyc.gtfsrt.tds;

import com.google.common.collect.Maps;
import org.onebusaway.exceptions.ServiceException;
import org.onebusaway.geospatial.model.CoordinateBounds;
import org.onebusaway.geospatial.model.EncodedPolylineBean;
import org.onebusaway.gtfs.impl.GtfsRelationalDaoImpl;
import org.onebusaway.gtfs.model.*;
import org.onebusaway.gtfs.model.calendar.ServiceDate;
import org.onebusaway.gtfs.serialization.GtfsReader;
import org.onebusaway.gtfs.services.GtfsRelationalDao;
import org.onebusaway.nyc.gtfsrt.util.BlockTripMapReader;
import org.onebusaway.nyc.transit_data.services.NycTransitDataService;
import org.onebusaway.realtime.api.TimepointPredictionRecord;
import org.onebusaway.transit_data.OccupancyStatusBean;
import org.onebusaway.transit_data.model.*;
import org.onebusaway.transit_data.model.blocks.BlockBean;
import org.onebusaway.transit_data.model.blocks.BlockInstanceBean;
import org.onebusaway.transit_data.model.blocks.ScheduledBlockLocationBean;
import org.onebusaway.transit_data.model.config.BundleMetadata;
import org.onebusaway.transit_data.model.problems.ETripProblemGroupBy;
import org.onebusaway.transit_data.model.problems.StopProblemReportBean;
import org.onebusaway.transit_data.model.problems.StopProblemReportQueryBean;
import org.onebusaway.transit_data.model.problems.StopProblemReportSummaryBean;
import org.onebusaway.transit_data.model.problems.TripProblemReportBean;
import org.onebusaway.transit_data.model.problems.TripProblemReportQueryBean;
import org.onebusaway.transit_data.model.problems.TripProblemReportSummaryBean;
import org.onebusaway.transit_data.model.realtime.CurrentVehicleEstimateBean;
import org.onebusaway.transit_data.model.realtime.CurrentVehicleEstimateQueryBean;
import org.onebusaway.transit_data.model.realtime.VehicleLocationRecordBean;
import org.onebusaway.transit_data.model.realtime.VehicleLocationRecordQueryBean;
import org.onebusaway.realtime.api.VehicleOccupancyRecord;
import org.onebusaway.transit_data.model.service_alerts.ServiceAlertBean;
import org.onebusaway.transit_data.model.service_alerts.ServiceAlertRecordBean;
import org.onebusaway.transit_data.model.service_alerts.SituationQueryBean;
import org.onebusaway.transit_data.model.trip_mods.TripModificationDiff;
import org.onebusaway.transit_data.model.trips.*;
import org.onebusaway.transit_data_federation.services.transit_graph.TripEntry;

import java.io.File;
import java.net.URL;
import java.util.*;

import static org.junit.Assert.fail;

/**
 * GTFS-backed TransitDataService for testing. Not all methods are implemented.
 */
public class MockTransitDataService implements NycTransitDataService {

    private GtfsRelationalDao _dao;
    private Map<String, VehicleLocationRecordBean> _vehicleLocations;
    private BlockTripMap _tripsForBlock;

    public MockTransitDataService(String defaultAgencyId, String gtfsFile, String blockTripFile) {
        GtfsReader reader = new GtfsReader();
        GtfsRelationalDaoImpl dao = new GtfsRelationalDaoImpl();
        reader.setEntityStore(dao);

        try {
            URL resource = this.getClass().getResource("/" + gtfsFile);
            File file = new File(resource.toURI());
            reader.setInputLocation(file);
            reader.setDefaultAgencyId(defaultAgencyId);
            reader.run();
        } catch (Exception e) {
            e.printStackTrace();
            fail("Exception when loading GTFS");
        }

        _dao = dao;
        _vehicleLocations = Maps.newHashMap();
        _tripsForBlock = new BlockTripMap(_dao);

        // set blocks in trip
        Map<String, String> tripIdToBlockId = new BlockTripMapReader().getTripToBlockMap(blockTripFile);
        for (Trip trip : _dao.getAllTrips()) {
            String blockId = tripIdToBlockId.get(trip.getId().toString());
            if (blockId != null)
                trip.setBlockId(blockId);
        }
    }

    @Override
    public Collection<TimepointPredictionRecord> getPredictionRecordsForVehicleAndTripStatus(String vehicleId, TripStatusBean tripStatus) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Collection<TimepointPredictionRecord> getPredictionRecordsForVehicleAndTrip(String vehicleId, String tripId) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Boolean stopHasRevenueServiceOnRoute(String agencyId, String stopId, String routeId, String directionId) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Boolean stopHasRevenueService(String agencyId, String stopId) {
        throw new UnsupportedOperationException();
    }


    @Override
    public boolean isTripCancelled(AgencyAndId tripId) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ListBean<CancelledTripBean> getAllCancelledTrips() {
        throw new UnsupportedOperationException();
    }

    @Override
    public void overrideCancelledTrips(List<CancelledTripBean> beans) {

    }

    @Override
    public boolean isVehicleStroller(AgencyAndId vehicleId) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Set<AgencyAndId> getAllStrollerVehicles() {
        throw new UnsupportedOperationException();
    }

    @Override
    public void overrideStrollerVehicles(List<AgencyAndId> busIds) {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean isRouteExpress(AgencyAndId routeId) {
        return false;
    }

    @Override
    public Set<AgencyAndId> getExpressRoutes() {
        return null;
    }

    @Override
    public List<StopBean> getAllRevenueStops(AgencyWithCoverageBean agencyWithCoverageBean) {
        return null;
    }

    @Override
    public ListBean<ConsolidatedStopMapBean> getAllConsolidatedStops() {
        return null;
    }

    @Override
    public ListBean<ServiceAlertRecordBean> getAllServiceAlertRecordsForAgencyId(String s) {
        return null;
    }

    @Override
    public List<AgencyWithCoverageBean> getAgenciesWithCoverage() throws ServiceException {
        throw new UnsupportedOperationException();
    }

    @Override
    public AgencyBean getAgency(String s) throws ServiceException {
        throw new UnsupportedOperationException();
    }

    @Override
    public RoutesBean getRoutes(SearchQueryBean searchQueryBean) throws ServiceException {
        throw new UnsupportedOperationException();
    }

    @Override
    public RouteBean getRouteForId(String s) throws ServiceException {
        throw new UnsupportedOperationException();
    }

    @Override
    public ListBean<String> getRouteIdsForAgencyId(String s) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ListBean<RouteBean> getRoutesForAgencyId(String s) {
        throw new UnsupportedOperationException();
    }

    @Override
    public StopsForRouteBean getStopsForRoute(String s) throws ServiceException {
        throw new UnsupportedOperationException();
    }

    @Override
    public StopsForRouteBean getStopsForRouteForServiceDate(String s, ServiceDate serviceDate) throws ServiceException {
        return null;
    }

    @Override
    public TripBean getTrip(String s) throws ServiceException {
        Trip trip = _dao.getTripForId(AgencyAndId.convertFromString(s));
        return tripBean(trip);
    }

    @Override
    public TripDetailsBean getSingleTripDetails(TripDetailsQueryBean tripDetailsQueryBean) throws ServiceException {
        throw new UnsupportedOperationException();
    }

    @Override
    public ListBean<TripDetailsBean> getTripDetails(TripDetailsQueryBean tripDetailsQueryBean) throws ServiceException {
        String vehicleId = tripDetailsQueryBean.getVehicleId();
        VehicleLocationRecordBean vlrb = _vehicleLocations.get(vehicleId);
        if (vlrb == null)
            return null;

        AgencyAndId tripId = AgencyAndId.convertFromString(tripDetailsQueryBean.getTripId());
        Trip trip = _dao.getTripForId(tripId);
        List<TripDetailsBean> ret = Collections.singletonList(tripDetailsBean(trip, vlrb));
        return new ListBean<TripDetailsBean>(ret, false);
    }

    @Override
    public ListBean<TripDetailsBean> getTripsForBounds(TripsForBoundsQueryBean tripsForBoundsQueryBean) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ListBean<TripDetailsBean> getTripsForRoute(TripsForRouteQueryBean tripsForRouteQueryBean) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ListBean<TripDetailsBean> getTripsForAgency(TripsForAgencyQueryBean tripsForAgencyQueryBean) {
        throw new UnsupportedOperationException();
    }

    @Override
    public BlockBean getBlockForId(String s) {
        throw new UnsupportedOperationException();
    }

    @Override
    public BlockInstanceBean getBlockInstance(String s, long l) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ScheduledBlockLocationBean getScheduledBlockLocationFromScheduledTime(String s, long l, int i) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<BlockInstanceBean> getActiveBlocksForRoute(AgencyAndId agencyAndId, long l, long l1) {
        throw new UnsupportedOperationException();
    }

    @Override
    public VehicleStatusBean getVehicleForAgency(String id, long time) {
        VehicleLocationRecordBean vlrb = _vehicleLocations.get(id);
        VehicleStatusBean vsb = new VehicleStatusBean();
        vsb.setLastUpdateTime(vlrb.getTimeOfRecord());
        vsb.setLastLocationUpdateTime(vlrb.getTimeOfLocationUpdate());
        vsb.setLocation(vlrb.getCurrentLocation());
        vsb.setPhase(vlrb.getPhase());
        vsb.setStatus(vlrb.getStatus());
        vsb.setVehicleId(vlrb.getVehicleId());

        TripForVehicleQueryBean query = new TripForVehicleQueryBean();
        query.setVehicleId(id);
        query.setTime(new Date(time));
        TripDetailsBean tdb = getTripDetailsForVehicleAndTime(query);

        vsb.setTrip(tdb.getTrip());
        vsb.setTripStatus(tdb.getStatus());

        return vsb;
    }

    @Override
    public ListBean<VehicleStatusBean> getAllVehiclesForAgency(String s, long l) {
        throw new UnsupportedOperationException();
    }

    @Override
    public VehicleLocationRecordBean getVehicleLocationRecordForVehicleId(String s, long l) {
        throw new UnsupportedOperationException();
    }

    @Override
    public VehicleLocationRecordBean getVehiclePositionForVehicleId(String s) {
        return null;
    }

    @Override
    public ListBean<VehicleLocationRecordBean> getVehicleLocationRecords(VehicleLocationRecordQueryBean vehicleLocationRecordQueryBean) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void submitVehicleLocation(VehicleLocationRecordBean vlrb) {
        _vehicleLocations.put(vlrb.getVehicleId(), vlrb);
    }

    @Override
    public void resetVehicleLocation(String s) {
        _vehicleLocations.remove(s);
    }

    private Map<AgencyAndId, VehicleOccupancyRecord> _vehicleOccupancyCache
            = new HashMap<AgencyAndId, VehicleOccupancyRecord>();
    @Override
    public void addVehicleOccupancyRecord(VehicleOccupancyRecord vehicleOccupancyRecord) {
        _vehicleOccupancyCache.put(vehicleOccupancyRecord.getVehicleId(), vehicleOccupancyRecord);
    }

    @Override
    public VehicleOccupancyRecord getLastVehicleOccupancyRecordForVehicleId(AgencyAndId vehicleId) {
        return _vehicleOccupancyCache.get(vehicleId);
    }

    @Override
    public VehicleOccupancyRecord getVehicleOccupancyRecordForVehicleIdAndRoute(AgencyAndId vehicleId, String routeId, String directionId) {
        return _vehicleOccupancyCache.get(vehicleId);
    }

    @Override
    public TripDetailsBean getTripDetailsForVehicleAndTime(TripForVehicleQueryBean tripForVehicleQueryBean) {
        String vehicleId = tripForVehicleQueryBean.getVehicleId();
        VehicleLocationRecordBean vlrb = _vehicleLocations.get(vehicleId);
        if (vlrb == null)
            return null;

        AgencyAndId tripId = AgencyAndId.convertFromString(vlrb.getTripId());
        for (Trip trip : _dao.getAllTrips()) {
            if (trip.getId().equals(tripId)) {
                return tripDetailsBean(trip, vlrb);
            }
        }

        return null;
    }

    @Override
    public StopWithArrivalsAndDeparturesBean getStopWithArrivalsAndDepartures(String s, ArrivalsAndDeparturesQueryBean arrivalsAndDeparturesQueryBean) throws ServiceException {
        throw new UnsupportedOperationException();
    }

    @Override
    public StopsWithArrivalsAndDeparturesBean getStopsWithArrivalsAndDepartures(Collection<String> collection, ArrivalsAndDeparturesQueryBean arrivalsAndDeparturesQueryBean) throws ServiceException {
        throw new UnsupportedOperationException();
    }

    @Override
    public ArrivalAndDepartureBean getArrivalAndDepartureForStop(ArrivalAndDepartureForStopQueryBean arrivalAndDepartureForStopQueryBean) throws ServiceException {
        throw new UnsupportedOperationException();
    }

    @Override
    public String registerAlarmForArrivalAndDepartureAtStop(ArrivalAndDepartureForStopQueryBean arrivalAndDepartureForStopQueryBean, RegisterAlarmQueryBean registerAlarmQueryBean) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void cancelAlarmForArrivalAndDepartureAtStop(String s) {
        throw new UnsupportedOperationException();
    }

    @Override
    public StopScheduleBean getScheduleForStop(String s, Date date) throws ServiceException {
        throw new UnsupportedOperationException();
    }

    @Override
    public StopsBean getStops(SearchQueryBean searchQueryBean) throws ServiceException {
        throw new UnsupportedOperationException();
    }

    @Override
    public StopsBean getStopsByName(String s) throws ServiceException {
        throw new UnsupportedOperationException();
    }

    @Override
    public StopBean getStop(String s) throws ServiceException {
        throw new UnsupportedOperationException();
    }

    @Override
    public StopBean getStopForServiceDate(String s, ServiceDate serviceDate) throws ServiceException {
        throw new UnsupportedOperationException();
    }

    @Override
    public ListBean<String> getStopIdsForAgencyId(String s) {
        throw new UnsupportedOperationException();
    }

    @Override
    public EncodedPolylineBean getShapeForId(String s) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ListBean<String> getShapeIdsForAgencyId(String s) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ListBean<CurrentVehicleEstimateBean> getCurrentVehicleEstimates(CurrentVehicleEstimateQueryBean currentVehicleEstimateQueryBean) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<OccupancyStatusBean> getHistoricalRidershipForStop(HistoricalOccupancyByStopQueryBean historicalOccupancyByStopQueryBean) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<OccupancyStatusBean> getAllHistoricalRiderships(long l) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<OccupancyStatusBean> getHistoricalRidershipsForTrip(AgencyAndId agencyAndId, long l) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<OccupancyStatusBean> getHistoricalRidershipsForRoute(AgencyAndId agencyAndId, long l) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<OccupancyStatusBean> getHistoricalRiderships(AgencyAndId agencyAndId, AgencyAndId agencyAndId1, AgencyAndId agencyAndId2, long l) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ServiceAlertBean createServiceAlert(String s, ServiceAlertBean serviceAlertBean) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void updateServiceAlert(ServiceAlertBean serviceAlertBean) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ServiceAlertBean copyServiceAlert(String s, ServiceAlertBean serviceAlertBean) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void removeServiceAlert(String s) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ServiceAlertBean getServiceAlertForId(String s) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ListBean<ServiceAlertBean> getAllServiceAlertsForAgencyId(String s) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void removeAllServiceAlertsForAgencyId(String s) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ListBean<ServiceAlertBean> getServiceAlerts(SituationQueryBean situationQueryBean) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void reportProblemWithStop(StopProblemReportBean stopProblemReportBean) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ListBean<StopProblemReportSummaryBean> getStopProblemReportSummaries(StopProblemReportQueryBean stopProblemReportQueryBean) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ListBean<StopProblemReportBean> getStopProblemReports(StopProblemReportQueryBean stopProblemReportQueryBean) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<StopProblemReportBean> getAllStopProblemReportsForStopId(String s) {
        throw new UnsupportedOperationException();
    }

    @Override
    public StopProblemReportBean getStopProblemReportForStopIdAndId(String s, long l) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void deleteStopProblemReportForStopIdAndId(String s, long l) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void reportProblemWithTrip(TripProblemReportBean tripProblemReportBean) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ListBean<TripProblemReportSummaryBean> getTripProblemReportSummaries(TripProblemReportQueryBean tripProblemReportQueryBean) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ListBean<TripProblemReportSummaryBean> getTripProblemReportSummariesByGrouping(TripProblemReportQueryBean tripProblemReportQueryBean, ETripProblemGroupBy eTripProblemGroupBy) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ListBean<TripProblemReportBean> getTripProblemReports(TripProblemReportQueryBean tripProblemReportQueryBean) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<TripProblemReportBean> getAllTripProblemReportsForTripId(String s) {
        throw new UnsupportedOperationException();
    }

    @Override
    public TripProblemReportBean getTripProblemReportForTripIdAndId(String s, long l) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void updateTripProblemReport(TripProblemReportBean tripProblemReportBean) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void deleteTripProblemReportForTripIdAndId(String s, long l) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<String> getAllTripProblemReportLabels() {
        throw new UnsupportedOperationException();
    }

    @Override
    public String getActiveBundleId() {
        throw new UnsupportedOperationException();
    }

    @Override
    public BundleMetadata getBundleMetadata() {
        return null;
    }

    @Override
    public Collection<TimepointPredictionRecord> getPredictionRecordsForTrip(String s, TripStatusBean tripStatusBean) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Boolean routeHasUpcomingScheduledService(String s, long l, String s1, String s2) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Boolean stopHasUpcomingScheduledService(String s, long l, String s1, String s2, String s3) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<String> getSearchSuggestions(String s, String s1) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Map<String, List<CoordinateBounds>> getAgencyIdsWithCoverageArea() {
        throw new UnsupportedOperationException();
    }

    @Override
    public void blockUntilBundleIsReady() {
        throw new UnsupportedOperationException();
    }

    @Override
    public Collection<TripModificationDiff> getAllTripModificationDiffs(String serviceDate) {
        throw new UnsupportedOperationException();
    }

    @Override
    public TripModificationDiff getTripModificationDiff(AgencyAndId tripId, String serviceDate) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Map<AgencyAndId, TripModificationDiff> getAllTripModificationDiffsById(String serviceDate) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Map<String, List<TripModificationDiff>> getTripModificationDiffsByDirectionForRoute(String routeId,
                                                                                            String serviceDate) {
        throw new UnsupportedOperationException();
    }

    @Override
    public TripModificationDiff getTripModificationDiffStopChangesOnly(AgencyAndId tripId, String serviceDate) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Map<String, TimepointPredictionRecord> getPredictionRecordsForVehicleAndTripByStopId(String vehicleId, String id) {
        throw new UnsupportedOperationException();
    }

    // Helper functions

    public List<StopTime> getStopTimesForTrip(TripBean bean) {
        Trip trip = _dao.getTripForId(new AgencyAndId("MTA NYCT", bean.getId()));
        return _dao.getStopTimesForTrip(trip);
    }
    
    private TripBean tripBean(Trip trip) {
        TripBean bean = new TripBean();
        bean.setBlockId(trip.getBlockId());
        bean.setDirectionId(trip.getDirectionId());
        bean.setId(trip.getId().getId());
        bean.setRouteShortName(trip.getRouteShortName());
        bean.setServiceId(trip.getServiceId().getId());
        bean.setShapeId(trip.getShapeId().getId());
        bean.setTripHeadsign(trip.getTripHeadsign());
        bean.setTripShortName(trip.getTripShortName());
        bean.setRoute(routeBean(trip.getRoute()));
        // need this? bean.setTotalTripDistance();
        return bean;
    }

    private TripDetailsBean tripDetailsBean(Trip trip, VehicleLocationRecordBean vlrb) {
        TripDetailsBean bean = new TripDetailsBean();
        TripBean tripBean = tripBean(trip);
        bean.setTrip(tripBean);
        bean.setTripId(trip.getId().getId());
        bean.setServiceDate(vlrb.getServiceDate());
        bean.setStatus(tripStatusBean(trip, tripBean, vlrb));
        bean.setSchedule(createScheduleForTrip(trip));
        return bean;
    }

    private RouteBean routeBean(Route route) {
        RouteBean.Builder builder = RouteBean.builder();
        builder.setId(route.getId().toString());
        builder.setColor(route.getColor());
        builder.setDescription(route.getDesc());
        builder.setLongName(route.getLongName());
        builder.setShortName(route.getShortName());
        builder.setType(route.getType());
        builder.setUrl(route.getUrl());
        return builder.create();
    }

    private TripStatusBean tripStatusBean(Trip trip, TripBean tripBean, VehicleLocationRecordBean vlrb) {
        TripStatusBean status = new TripStatusBean();
        status.setServiceDate(vlrb.getServiceDate());
        status.setActiveTrip(tripBean);
        status.setVehicleId(vlrb.getVehicleId());
        long time = vlrb.getTimeOfLocationUpdate();
        if (time <= 0)
            time = vlrb.getTimeOfRecord();
        status.setLastUpdateTime(time);
        status.setScheduleDeviation(vlrb.getScheduleDeviation());
        // distance along block. need block data structure
        status.setLocation(vlrb.getCurrentLocation());
        status.setOrientation(vlrb.getCurrentOrientation());
        status.setStatus(vlrb.getStatus());
        status.setPhase(vlrb.getPhase());

        VehicleOccupancyRecord vehicleOccupancyRecord = _vehicleOccupancyCache.get(vlrb.getVehicleId());
        if (vehicleOccupancyRecord != null && vehicleOccupancyRecord.getOccupancyStatus() != null) {
            status.setOccupancyStatus(vehicleOccupancyRecord.getOccupancyStatus().valueOf());
        }

        double distanceAlongTrip = vlrb.getDistanceAlongBlock() - getAccumulatedBlockDistanceForTrip(trip);
        status.setDistanceAlongTrip(distanceAlongTrip);

        long secondsIntoDay = (time - vlrb.getServiceDate())/1000;
        long scheduleTimeForLocation = secondsIntoDay - (long) vlrb.getScheduleDeviation();
        // set next stop
        List<StopTime> stopTimes = _dao.getStopTimesForTrip(trip);
        for (StopTime st : stopTimes) {
            // If arrival at stop is after the scheduled time to be at this location, we found the next stop
            if (st.getArrivalTime() >= scheduleTimeForLocation) {
                status.setNextStop(stopBean(st.getStop()));
                break;
            }
        }

        return status;
    }

    private StopBean stopBean(StopLocation stop) {
        StopBean bean = new StopBean();
        bean.setId(stop.getId().toString());
        bean.setName(stop.getName());
        return bean;
    }

    private TripStopTimesBean createScheduleForTrip(Trip trip) {
        TripStopTimesBean schedule = new TripStopTimesBean();
        for (StopTime stopTime : _dao.getStopTimesForTrip(trip)) {
            TripStopTimeBean bean = new TripStopTimeBean();
            bean.setStop(stopBean(stopTime.getStop()));
            bean.setArrivalTime(stopTime.getArrivalTime());
            bean.setDepartureTime(stopTime.getDepartureTime());
            bean.setDistanceAlongTrip(stopTime.getShapeDistTraveled()); // todo units
            schedule.addStopTime(bean);
        }
        return schedule;
    }

    private double getAccumulatedBlockDistanceForTrip(Trip trip) {
        double distance = 0;
        SortedSet<? extends TripEntry> trips = _tripsForBlock.getOrderedBlockTripsForTrip(trip);
        for (TripEntry t : trips) {
            if (t.getId().equals(trip.getId()))
                break;
            distance += t.getTotalTripDistance();
        }
        return distance;
    }

}
