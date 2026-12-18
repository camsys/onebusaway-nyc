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

package org.onebusaway.nyc.presentation.impl.realtime;

import org.junit.Before;
import org.junit.Test;
import org.onebusaway.geospatial.model.CoordinatePoint;
import org.onebusaway.gtfs.model.AgencyAndId;
import org.onebusaway.nyc.presentation.impl.realtime.siri.OnwardCallsMode;
import org.onebusaway.nyc.presentation.impl.realtime.siri.SiriBuilderServiceHelperImpl;
import org.onebusaway.nyc.presentation.impl.realtime.siri.SiriMonitoredCallBuilderServiceImpl;
import org.onebusaway.nyc.presentation.impl.realtime.siri.SiriMonitoredVehicleJourneyBuilderServiceImpl;
import org.onebusaway.nyc.presentation.impl.realtime.siri.SiriOnwardCallsBuilderServiceImpl;
import org.onebusaway.nyc.presentation.service.realtime.PredictionsSupportService;
import org.onebusaway.nyc.presentation.service.realtime.PresentationService;
import org.onebusaway.nyc.siri.support.SiriDistanceExtension;
import org.onebusaway.nyc.transit_data.services.NycTransitDataService;
import org.onebusaway.realtime.api.TimepointPredictionRecord;
import org.onebusaway.transit_data.model.AgencyBean;
import org.onebusaway.transit_data.model.ArrivalAndDepartureBean;
import org.onebusaway.transit_data.model.ArrivalsAndDeparturesQueryBean;
import org.onebusaway.transit_data.model.RouteBean;
import org.onebusaway.transit_data.model.StopBean;
import org.onebusaway.transit_data.model.StopWithArrivalsAndDeparturesBean;
import org.onebusaway.transit_data.model.blocks.BlockConfigurationBean;
import org.onebusaway.transit_data.model.blocks.BlockInstanceBean;
import org.onebusaway.transit_data.model.blocks.BlockStopTimeBean;
import org.onebusaway.transit_data.model.blocks.BlockTripBean;
import org.onebusaway.transit_data.model.schedule.StopTimeBean;
import org.onebusaway.transit_data.model.trips.TripBean;
import org.onebusaway.transit_data.model.trips.TripStatusBean;
import uk.org.siri.siri.MonitoredStopVisitStructure;
import uk.org.siri.siri.MonitoredVehicleJourneyStructure;
import uk.org.siri.siri.OnwardCallStructure;
import uk.org.siri.siri.ProgressStatusEnumeration;
import uk.org.siri.siri.VehicleActivityStructure.MonitoredVehicleJourney;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A stop the predictions feed marks SKIPPED gets no expected time (the builders would show its
 * unknown time as "now") and is marked CANCELLED; the realtime service leaves it out unless a stop
 * monitoring request asks for cancelled trips.
 */
public class SkippedStopSupportTest {

  private static final String TRIP_ID = "TRIP";

  private SiriMonitoredVehicleJourneyBuilderServiceImpl mvjService;
  private NycTransitDataService tds;
  private PresentationService presentation;
  private TripBean trip;
  private TripStatusBean status;
  private long now;

  @Before
  public void before() {
    now = System.currentTimeMillis();
    trip = tripBean();
    status = new TripStatusBean();
    status.setLocation(new CoordinatePoint(40.7, -74.0));
    status.setPhase("IN_PROGRESS");
    status.setStatus("normal");
    status.setActiveTrip(trip);
    status.setDistanceAlongTrip(250); // stops 3, 4 and 5 ahead
    status.setVehicleId("MTA NYCT_1");
    StopBean next = new StopBean();
    next.setId("3");
    status.setNextStop(next);

    BlockConfigurationBean config = new BlockConfigurationBean();
    config.setBlockId("BLOCK");
    BlockTripBean blockTrip = new BlockTripBean();
    blockTrip.setTrip(trip);
    blockTrip.setDistanceAlongBlock(0);
    blockTrip.setBlockStopTimes(blockStopTimes());
    List<BlockTripBean> trips = new ArrayList<>();
    trips.add(blockTrip);
    config.setTrips(trips);
    BlockInstanceBean block = new BlockInstanceBean();
    block.setBlockConfiguration(config);

    tds = mock(NycTransitDataService.class);
    when(tds.getBlockInstance(eq("BLOCK"), anyLong())).thenReturn(block);
    when(tds.stopHasRevenueServiceOnRoute(any(), any(), any(), any())).thenReturn(true);

    presentation = mock(PresentationService.class);
    when(presentation.hasFormalBlockLevelMatch(any(TripStatusBean.class))).thenReturn(true);
    when(presentation.getPresentableDistance(any(SiriDistanceExtension.class))).thenReturn("near");

    SiriBuilderServiceHelperImpl helper = new SiriBuilderServiceHelperImpl();
    helper.setNycTransitDataService(tds);

    SiriMonitoredCallBuilderServiceImpl monitoredCalls = new SiriMonitoredCallBuilderServiceImpl();
    monitoredCalls.setNycTransitDataService(tds);
    monitoredCalls.setPresentationService(presentation);
    monitoredCalls.setSiriBuilderServiceHelper(helper);

    SiriOnwardCallsBuilderServiceImpl onwardCalls = new SiriOnwardCallsBuilderServiceImpl();
    onwardCalls.setNycTransitDataService(tds);
    onwardCalls.setPresentationService(presentation);
    onwardCalls.setSiriBuilderServiceHelper(helper);

    mvjService = new SiriMonitoredVehicleJourneyBuilderServiceImpl();
    mvjService.setNycTransitDataService(tds);
    mvjService.setPresentationService(presentation);
    mvjService.setMonitoredCallBuilderService(monitoredCalls);
    mvjService.setSiriOnwardCallsBuilderService(onwardCalls);
  }

  @Test
  public void skippedStopsGetNoTimeAndAreMarkedCancelled() {
    MonitoredVehicleJourney journey = journeyAt("3", predictions("3"));

    assertNull(journey.getMonitoredCall().getExpectedArrivalTime());
    assertNull(journey.getMonitoredCall().getExpectedDepartureTime());
    assertEquals(ProgressStatusEnumeration.CANCELLED, journey.getMonitoredCall().getArrivalStatus());
    assertTrue(SkippedStopSupport.hasSkippedMonitoredCall(journey));

    List<OnwardCallStructure> calls = journey.getOnwardCalls().getOnwardCall();
    assertEquals(3, calls.size());
    assertEquals("3", calls.get(0).getStopPointRef().getValue());
    assertNull(calls.get(0).getExpectedArrivalTime());
    assertEquals(ProgressStatusEnumeration.CANCELLED, calls.get(0).getArrivalStatus());
    assertNotNull(calls.get(1).getExpectedArrivalTime());
    assertNull(calls.get(1).getArrivalStatus());

    SkippedStopSupport.removeSkippedOnwardCalls(journey);
    assertEquals("served stops are kept", 2, calls.size());
    assertEquals("4", calls.get(0).getStopPointRef().getValue());
  }

  @Test
  public void vehicleMonitoringTakesTheNextServedStopAsMonitoredCall() {
    assertEquals("nothing skipped", "3", monitoredStop(journey(predictions())));
    assertEquals("4", monitoredStop(journey(predictions("3"))));
    assertEquals("a run of skipped stops", "5", monitoredStop(journey(predictions("3", "4"))));
    assertEquals("every stop left skipped", "3", monitoredStop(journey(predictions("3", "4", "5"))));

    MonitoredVehicleJourney journey = journey(predictions("3"));
    assertNotNull(journey.getMonitoredCall().getExpectedArrivalTime());
    assertNull(journey.getMonitoredCall().getArrivalStatus());
    SkippedStopSupport.removeSkippedOnwardCalls(journey);
    assertEquals("4", journey.getOnwardCalls().getOnwardCall().get(0).getStopPointRef().getValue());
  }

  @Test
  public void nextServedStopIsAheadOfTheBusOnATripThatVisitsAStopTwice() {
    // stops 3, 2, 3, 4: the bus is past the first two, and stop 3 is skipped
    BlockTripBean loop = new BlockTripBean();
    loop.setTrip(trip);
    loop.setDistanceAlongBlock(0);
    List<BlockStopTimeBean> stops = blockStopTimes();
    stops.remove(4);
    stops.get(0).getStopTime().getStop().setId("3");
    stops.get(1).getStopTime().getStop().setId("2");
    loop.setBlockStopTimes(stops);

    StopBean served = SkippedStopSupport.nextServedStop(status, TRIP_ID, Collections.singletonList(loop), predictions("3"));

    assertEquals("not stop 2, which the bus has passed", "4", served.getId());
  }

  @Test
  public void stopMonitoringHidesVisitAtSkippedStop() throws Exception {
    assertTrue(stopVisits("3", predictions("3"), false).isEmpty());
  }

  @Test
  public void stopMonitoringKeepsVisitAtServedStopAndDropsSkippedOnwardCalls() throws Exception {
    List<MonitoredStopVisitStructure> visits = stopVisits("4", predictions("3"), false);

    assertEquals(1, visits.size());
    MonitoredVehicleJourneyStructure journey = visits.get(0).getMonitoredVehicleJourney();
    assertFalse(SkippedStopSupport.hasSkippedMonitoredCall(journey));
    assertNotNull(journey.getMonitoredCall().getExpectedArrivalTime());
    List<String> onward = new ArrayList<>();
    journey.getOnwardCalls().getOnwardCall().forEach(c -> onward.add(c.getStopPointRef().getValue()));
    assertEquals("skipped stop 3 dropped", Arrays.asList("4", "5"), onward);
  }

  @Test
  public void stopMonitoringWithShowCancelledKeepsSkippedVisitMarked() throws Exception {
    List<MonitoredStopVisitStructure> visits = stopVisits("3", predictions("3"), true);

    assertEquals(1, visits.size());
    MonitoredVehicleJourneyStructure journey = visits.get(0).getMonitoredVehicleJourney();
    assertEquals(ProgressStatusEnumeration.CANCELLED, journey.getMonitoredCall().getArrivalStatus());
    assertNull(journey.getMonitoredCall().getExpectedArrivalTime());
  }

  /** Stop monitoring at the given stop through RealtimeServiceImpl, with one arrival: this test's vehicle. */
  private List<MonitoredStopVisitStructure> stopVisits(String stopId,
      Map<String, SiriSupportPredictionTimepointRecord> predictions, boolean showCancelled) throws Exception {
    StopBean stop = new StopBean();
    stop.setId(stopId);
    stop.setName("stop " + stopId);
    ArrivalAndDepartureBean ad = new ArrivalAndDepartureBean();
    ad.setTrip(trip);
    ad.setTripStatus(status);
    ad.setStop(stop);
    StopWithArrivalsAndDeparturesBean arrivals = new StopWithArrivalsAndDeparturesBean(stop,
        new ArrayList<>(Collections.singletonList(ad)), new ArrayList<>(), new ArrayList<>());
    when(tds.getStopWithArrivalsAndDepartures(eq(stopId), any(ArrivalsAndDeparturesQueryBean.class))).thenReturn(arrivals);
    when(presentation.useTimePredictionsIfAvailable()).thenReturn(true);
    when(presentation.include(any(TripStatusBean.class))).thenReturn(true);
    when(presentation.include(any(ArrivalAndDepartureBean.class), any(TripStatusBean.class))).thenReturn(true);
    PredictionsSupportService predictionsSupport = mock(PredictionsSupportService.class);
    when(predictionsSupport.getStopIdToPredictionRecordMap(any(TripStatusBean.class))).thenReturn(predictions);

    RealtimeServiceImpl service = new RealtimeServiceImpl();
    setField(service, "_nycTransitDataService", tds);
    setField(service, "_siriMvjBuilderService", mvjService);
    service.setPresentationService(presentation);
    service.setPredictionsSupportService(predictionsSupport);
    return service.getMonitoredStopVisitsForStop(stopId, Integer.MAX_VALUE, now, false, false, showCancelled);
  }

  /** The two collaborators RealtimeServiceImpl takes by field injection only. */
  private static void setField(Object target, String name, Object value) throws Exception {
    Field f = target.getClass().getDeclaredField(name);
    f.setAccessible(true);
    f.set(target, value);
  }

  private MonitoredVehicleJourney journey(Map<String, SiriSupportPredictionTimepointRecord> predictions) {
    return journeyAt(null, predictions);
  }

  private static String monitoredStop(MonitoredVehicleJourney journey) {
    return journey.getMonitoredCall().getStopPointRef().getValue();
  }

  /** With the given stop as the monitored call; null for the vehicle's next stop. */
  private MonitoredVehicleJourney journeyAt(String stopId, Map<String, SiriSupportPredictionTimepointRecord> predictions) {
    StopBean stop = null;
    if (stopId != null) {
      stop = new StopBean();
      stop.setId(stopId);
    }
    return mvjService.makeMonitoredVehicleJourney(trip, status, stop, predictions,
            OnwardCallsMode.VEHICLE_MONITORING, Integer.MAX_VALUE, now, false, false, false, new HashSet<>());
  }

  /** A prediction 5 minutes out at stops 3–5, with the given stops marked skipped instead. */
  private Map<String, SiriSupportPredictionTimepointRecord> predictions(String... skipped) {
    Map<String, SiriSupportPredictionTimepointRecord> map = new HashMap<>();
    for (String stopId : new String[] {"3", "4", "5"}) {
      TimepointPredictionRecord tpr = new TimepointPredictionRecord();
      tpr.setTimepointId(new AgencyAndId("MTA", stopId));
      boolean skip = false;
      for (String s : skipped) {
        skip |= s.equals(stopId);
      }
      if (skip) {
        tpr.setScheduleRealtionship(TimepointPredictionRecord.ScheduleRelationship.SKIPPED.getValue());
      } else {
        tpr.setTimepointPredictedArrivalTime(now + 300_000);
        tpr.setTimepointPredictedDepartureTime(now + 300_000);
      }
      SiriSupportPredictionTimepointRecord r = new SiriSupportPredictionTimepointRecord();
      r.setTripId(TRIP_ID);
      r.setStopId(stopId);
      r.setTimepointPredictionRecord(tpr);
      map.put(r.getKey(), r);
    }
    return map;
  }

  private static TripBean tripBean() {
    TripBean t = new TripBean();
    t.setId(TRIP_ID);
    t.setBlockId("BLOCK");
    RouteBean.Builder route = RouteBean.builder();
    route.setAgency(new AgencyBean());
    route.setId("ROUTE");
    t.setRoute(route.create());
    return t;
  }

  private static List<BlockStopTimeBean> blockStopTimes() {
    List<BlockStopTimeBean> out = new ArrayList<>();
    for (int i = 1; i < 6; i++) {
      StopBean stop = new StopBean();
      stop.setId(Integer.toString(i));
      StopTimeBean st = new StopTimeBean();
      st.setArrivalTime(36000 + 100 * i);
      st.setDepartureTime(36000 + 100 * i);
      st.setStop(stop);
      BlockStopTimeBean bst = new BlockStopTimeBean();
      bst.setDistanceAlongBlock(100 * i);
      bst.setStopTime(st);
      out.add(bst);
    }
    return out;
  }
}
