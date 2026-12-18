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

package org.onebusaway.nyc.webapp.actions.api.siri.impl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;
import org.onebusaway.geospatial.model.CoordinatePoint;
import org.onebusaway.gtfs.model.AgencyAndId;
import org.onebusaway.nyc.presentation.impl.realtime.SiriSupportPredictionTimepointRecord;
import org.onebusaway.nyc.presentation.service.realtime.PredictionsSupportService;
import org.onebusaway.nyc.presentation.service.realtime.PresentationService;
import org.onebusaway.nyc.transit_data.services.NycTransitDataService;
import org.onebusaway.nyc.webapp.actions.api.siri.impl.SiriSupportV2.OnwardCallsMode;
import org.onebusaway.nyc.webapp.actions.api.siri.model.DetailLevel;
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

import uk.org.siri.siri_2.CallStatusEnumeration;
import uk.org.siri.siri_2.MonitoredStopVisitStructure;
import uk.org.siri.siri_2.MonitoredVehicleJourneyStructure;
import uk.org.siri.siri_2.OnwardCallStructure;

/**
 * SkippedStopSupportTest for SIRI v2. The stop monitoring tests run through RealtimeServiceV2Impl: a
 * visit whose own stop is skipped is hidden unless the request asks for cancelled trips.
 */
public class SiriSupportV2SkippedStopTest {

  private static final String TRIP_ID = "MTA_TRIP";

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
    when(presentation.getPresentableDistance(anyDouble(), anyInt())).thenReturn("near");
  }

  @Test
  public void skippedStopsGetNoTimeAndAreMarkedCancelled() {
    MonitoredVehicleJourneyStructure journey = journeyAt("3", predictions("3"));

    assertNull(journey.getMonitoredCall().getExpectedArrivalTime());
    assertNull(journey.getMonitoredCall().getExpectedDepartureTime());
    assertEquals(CallStatusEnumeration.CANCELLED, journey.getMonitoredCall().getArrivalStatus());
    assertTrue(SiriSupportV2.hasSkippedMonitoredCall(journey));

    List<OnwardCallStructure> calls = journey.getOnwardCalls().getOnwardCall();
    assertEquals(3, calls.size());
    assertEquals("3", calls.get(0).getStopPointRef().getValue());
    assertNull(calls.get(0).getExpectedArrivalTime());
    assertEquals(CallStatusEnumeration.CANCELLED, calls.get(0).getArrivalStatus());
    assertNotNull(calls.get(1).getExpectedArrivalTime());
    assertNull(calls.get(1).getArrivalStatus());

    SiriSupportV2.removeSkippedOnwardCalls(journey);
    assertEquals("served stops are kept", 2, calls.size());
    assertEquals("4", calls.get(0).getStopPointRef().getValue());
  }

  @Test
  public void vehicleMonitoringTakesTheNextServedStopAsMonitoredCall() {
    assertEquals("nothing skipped", "3", monitoredStop(journey(predictions())));
    assertEquals("4", monitoredStop(journey(predictions("3"))));
    assertEquals("a run of skipped stops", "5", monitoredStop(journey(predictions("3", "4"))));
    assertEquals("every stop left skipped", "3", monitoredStop(journey(predictions("3", "4", "5"))));

    MonitoredVehicleJourneyStructure journey = journey(predictions("3"));
    assertNotNull(journey.getMonitoredCall().getExpectedArrivalTime());
    assertNull(journey.getMonitoredCall().getArrivalStatus());
    SiriSupportV2.removeSkippedOnwardCalls(journey);
    assertEquals("4", journey.getOnwardCalls().getOnwardCall().get(0).getStopPointRef().getValue());
  }

  @Test
  public void stopMonitoringHidesVisitAtSkippedStop() {
    assertTrue(stopVisits("3", predictions("3"), false).isEmpty());
  }

  @Test
  public void stopMonitoringKeepsVisitAtServedStopAndDropsSkippedOnwardCalls() {
    List<MonitoredStopVisitStructure> visits = stopVisits("4", predictions("3"), false);

    assertEquals(1, visits.size());
    MonitoredVehicleJourneyStructure journey = visits.get(0).getMonitoredVehicleJourney();
    assertFalse(SiriSupportV2.hasSkippedMonitoredCall(journey));
    assertNotNull(journey.getMonitoredCall().getExpectedArrivalTime());
    List<String> onward = new ArrayList<>();
    journey.getOnwardCalls().getOnwardCall().forEach(c -> onward.add(c.getStopPointRef().getValue()));
    assertEquals("skipped stop 3 dropped", Arrays.asList("4", "5"), onward);
  }

  @Test
  public void stopMonitoringWithShowCancelledKeepsSkippedVisitMarked() {
    List<MonitoredStopVisitStructure> visits = stopVisits("3", predictions("3"), true);

    assertEquals(1, visits.size());
    MonitoredVehicleJourneyStructure journey = visits.get(0).getMonitoredVehicleJourney();
    assertEquals(CallStatusEnumeration.CANCELLED, journey.getMonitoredCall().getArrivalStatus());
    assertNull(journey.getMonitoredCall().getExpectedArrivalTime());
  }

  /** Stop monitoring at the given stop through RealtimeServiceV2Impl, with one arrival: this test's vehicle. */
  private List<MonitoredStopVisitStructure> stopVisits(String stopId,
      Map<String, SiriSupportPredictionTimepointRecord> predictions, boolean showCancelled) {
    StopBean stop = new StopBean();
    stop.setId(stopId);
    stop.setName("stop " + stopId);
    ArrivalAndDepartureBean ad = new ArrivalAndDepartureBean();
    ad.setTrip(trip);
    ad.setTripStatus(status);
    ad.setStop(stop);
    StopWithArrivalsAndDeparturesBean arrivals = new StopWithArrivalsAndDeparturesBean(stop,
        new ArrayList<>(Collections.singletonList(ad)), new ArrayList<>(), new ArrayList<>());
    when(tds.getStopWithArrivalsAndDepartures(eq(stopId), any(ArrivalsAndDeparturesQueryBean.class)))
        .thenReturn(arrivals);
    when(presentation.useTimePredictionsIfAvailable()).thenReturn(true);
    when(presentation.include(any(TripStatusBean.class))).thenReturn(true);
    when(presentation.include(any(ArrivalAndDepartureBean.class), any(TripStatusBean.class))).thenReturn(true);
    PredictionsSupportService predictionsSupport = mock(PredictionsSupportService.class);
    when(predictionsSupport.getStopIdToPredictionRecordMap(any(TripStatusBean.class))).thenReturn(predictions);

    RealtimeServiceV2Impl service = new RealtimeServiceV2Impl();
    service.setNycTransitDataService(tds);
    service.setPresentationService(presentation);
    service.setPredictionsSupportService(predictionsSupport);
    return service.getMonitoredStopVisitsForStop(stopId, Integer.MAX_VALUE, DetailLevel.CALLS, now,
        new ArrayList<>(), new HashMap<>(), false, false, showCancelled);
  }

  private MonitoredVehicleJourneyStructure journey(Map<String, SiriSupportPredictionTimepointRecord> predictions) {
    return journeyAt(null, predictions);
  }

  private static String monitoredStop(MonitoredVehicleJourneyStructure journey) {
    return journey.getMonitoredCall().getStopPointRef().getValue();
  }

  /** With the given stop as the monitored call; null for the vehicle's next stop. */
  private MonitoredVehicleJourneyStructure journeyAt(String stopId,
      Map<String, SiriSupportPredictionTimepointRecord> predictions) {
    StopBean stop = null;
    if (stopId != null) {
      stop = new StopBean();
      stop.setId(stopId);
    }
    MonitoredVehicleJourneyStructure journey = new MonitoredVehicleJourneyStructure();
    SiriSupportV2.fillMonitoredVehicleJourney(journey, trip, status, stop, OnwardCallsMode.VEHICLE_MONITORING,
        presentation, tds, Integer.MAX_VALUE, predictions, DetailLevel.CALLS, now, null, false, false, false);
    return journey;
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
    route.setId("MTA_ROUTE");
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
