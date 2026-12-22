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
package org.onebusaway.nyc.webapp.actions.api.siri;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.xml.datatype.XMLGregorianCalendar;

import org.junit.Before;
import org.junit.Test;
import org.onebusaway.geospatial.model.CoordinatePoint;
import org.onebusaway.nyc.presentation.impl.realtime.RealtimeServiceImpl;
import org.onebusaway.nyc.presentation.impl.realtime.siri.SiriBuilderServiceHelperImpl;
import org.onebusaway.nyc.presentation.impl.realtime.siri.SiriMonitoredCallBuilderServiceImpl;
import org.onebusaway.nyc.presentation.impl.realtime.siri.SiriMonitoredVehicleJourneyBuilderServiceImpl;
import org.onebusaway.nyc.presentation.service.realtime.PredictionsSupportService;
import org.onebusaway.nyc.presentation.service.realtime.PresentationService;
import org.onebusaway.nyc.presentation.service.realtime.siri.SiriOnwardCallsBuilderService;
import org.onebusaway.nyc.transit_data.services.NycTransitDataService;
import org.onebusaway.nyc.util.configuration.ConfigurationService;
import org.onebusaway.nyc.webapp.actions.api.siri.impl.RealtimeServiceV2Impl;
import org.onebusaway.nyc.webapp.actions.api.siri.impl.SiriSupportV2.Filters;
import org.onebusaway.nyc.webapp.actions.api.siri.model.DetailLevel;
import org.onebusaway.transit_data.model.AgencyBean;
import org.onebusaway.transit_data.model.ArrivalAndDepartureBean;
import org.onebusaway.transit_data.model.ArrivalsAndDeparturesQueryBean;
import org.onebusaway.transit_data.model.ListBean;
import org.onebusaway.transit_data.model.RouteBean;
import org.onebusaway.transit_data.model.StopBean;
import org.onebusaway.transit_data.model.StopWithArrivalsAndDeparturesBean;
import org.onebusaway.transit_data.model.TransitDataConstants;
import org.onebusaway.transit_data.model.blocks.BlockConfigurationBean;
import org.onebusaway.transit_data.model.blocks.BlockInstanceBean;
import org.onebusaway.transit_data.model.blocks.BlockStopTimeBean;
import org.onebusaway.transit_data.model.blocks.BlockTripBean;
import org.onebusaway.transit_data.model.schedule.StopTimeBean;
import org.onebusaway.transit_data.model.trips.TripBean;
import org.onebusaway.transit_data.model.trips.TripStatusBean;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import uk.org.siri.siri_2.MonitoredStopVisitStructure;
import uk.org.siri.siri_2.MonitoredVehicleJourneyStructure;
import uk.org.siri.siri_2.VehicleStatusEnumeration;

/**
 * Stop monitoring, v1 and v2. v1 runs through StopMonitoringAction to the written response, v2
 * through RealtimeServiceV2Impl. The block is FIRST then SECOND; both trips serve stops 1 to 5.
 */
public class StopMonitoringTest {

  private static final long LAST_UPDATE = 1765000000000L;
  private static final int FIRST_START = 36000;
  private static final int SECOND_START = 50000;

  private final TripBean first = trip("MTA NYCT_FIRST");
  private final TripBean second = trip("MTA NYCT_SECOND");

  private NycTransitDataService tds;
  private PresentationService presentation;
  private PredictionsSupportService predictions;
  private long now;
  private String maximumStopVisits;

  @Before
  public void before() {
    now = System.currentTimeMillis();
    BlockConfigurationBean config = new BlockConfigurationBean();
    config.setBlockId("BLOCK");
    config.setTrips(Arrays.asList(blockTrip(first, 0, FIRST_START), blockTrip(second, 1000, SECOND_START)));
    BlockInstanceBean block = new BlockInstanceBean();
    block.setBlockConfiguration(config);

    tds = mock(NycTransitDataService.class);
    when(tds.getBlockInstance(eq("BLOCK"), anyLong())).thenReturn(block);
    when(tds.stopHasRevenueServiceOnRoute(any(), any(), any(), any())).thenReturn(true);
    when(tds.getStop(anyString())).thenAnswer(i -> stop(i.getArgument(0)));
    when(tds.getServiceAlerts(any())).thenReturn(new ListBean<>(new ArrayList<>(), false));

    predictions = mock(PredictionsSupportService.class);
    when(predictions.getStopIdToPredictionRecordMap(any(TripStatusBean.class))).thenReturn(new HashMap<>());

    presentation = mock(PresentationService.class);
    when(presentation.useTimePredictionsIfAvailable()).thenReturn(true);
    when(presentation.hasFormalBlockLevelMatch(any(TripStatusBean.class))).thenReturn(true);
    when(presentation.getPresentableDistance(anyDouble(), anyInt())).thenReturn("near");
    // the real filters keep a bus in service on the trip or on the trip before it, and drop a trip with no bus
    when(presentation.include(any(TripStatusBean.class)))
        .thenAnswer(i -> ((TripStatusBean) i.getArgument(0)).getVehicleId() != null);
    when(presentation.include(any(ArrivalAndDepartureBean.class), any(TripStatusBean.class))).thenReturn(true);
  }

  @Test
  public void cancelledTripHiddenByDefaultWhenBusIsOnPreviousTrip() throws Exception {
    arrivals("MTA_3", cancelled(second, bus(first, 450)));

    assertTrue(v1("MTA_3", false).isEmpty());
    assertTrue(v2("MTA_3", false).isEmpty());
  }

  @Test
  public void cancelledTripHiddenByDefaultWhenBusIsOnIt() throws Exception {
    arrivals("MTA_3", cancelled(first, bus(first, 150)));

    assertTrue(v1("MTA_3", false).isEmpty());
    assertTrue(v2("MTA_3", false).isEmpty());
  }

  @Test
  public void otherTripsShownByDefaultBesideACancelledTrip() throws Exception {
    arrivals("MTA_3", arrival(first, bus(first, 150)), cancelled(second, bus(first, 150)));

    List<JsonNode> v1 = v1("MTA_3", false);
    assertEquals(1, v1.size());
    assertEquals(first.getId(), tripId(v1.get(0)));
    List<MonitoredStopVisitStructure> v2 = v2("MTA_3", false);
    assertEquals(1, v2.size());
    assertEquals(first.getId(), tripId(v2.get(0)));
    assertNull(v2.get(0).getMonitoredVehicleJourney().getVehicleStatus());
  }

  @Test
  public void busOnACancelledTripDoesNotCountAsInServiceForTheStop() {
    String route = first.getRoute().getId();
    arrivals("MTA_3", cancelled(second, bus(first, 450)));
    assertFalse(v1Service().getVehiclesInServiceForStopAndRoute("MTA_3", route, now));
    assertFalse(v2Service().getVehiclesInServiceForStopAndRoute("MTA_3", route, now));

    arrivals("MTA_3", cancelled(second, bus(first, 150)), arrival(first, bus(first, 150)));
    assertTrue(v1Service().getVehiclesInServiceForStopAndRoute("MTA_3", route, now));
    assertTrue(v2Service().getVehiclesInServiceForStopAndRoute("MTA_3", route, now));
  }

  @Test
  public void cancelledTripMarkedWithShowCancelled() throws Exception {
    arrivals("MTA_3", cancelled(second, bus(first, 450)));

    JsonNode journey = v1("MTA_3", true).get(0).get("MonitoredVehicleJourney");
    assertEquals("MTA NYCT_1", journey.get("VehicleRef").asText());
    assertEquals("cancelled", journey.get("MonitoredCall").get("ArrivalStatus").asText());
    MonitoredStopVisitStructure v2 = v2("MTA_3", true).get(0);
    assertEquals(VehicleStatusEnumeration.CANCELLED, v2.getMonitoredVehicleJourney().getVehicleStatus());
    assertEquals("a real update time is kept", LAST_UPDATE,
        v2.getRecordedAtTime().toGregorianCalendar().getTimeInMillis());
  }

  @Test
  public void cancelledTripWhoseBusPassedTheStopDoesNotFailTheRequest() throws Exception {
    arrivals("MTA_2", cancelled(first, bus(first, 350)), arrival(second, bus(first, 350)));

    List<JsonNode> visits = v1("MTA_2", true);
    assertEquals("the other trip is still returned", 1, visits.size());
    assertEquals(second.getId(), tripId(visits.get(0)));
  }

  @Test
  public void everyCancelledTripWithoutABusIsReturned() throws Exception {
    arrivals("MTA_3", cancelled(first, noBus(first, 0)), cancelled(second, noBus(second, 0)));

    List<JsonNode> v1 = v1("MTA_3", true);
    assertEquals(2, v1.size());
    List<MonitoredStopVisitStructure> v2 = v2("MTA_3", true);
    assertEquals(2, v2.size());
    Map<String, String> vehicleByTrip = new HashMap<>();
    for (JsonNode visit : v1) {
      assertFalse(visit.get("MonitoredVehicleJourney").get("Monitored").asBoolean());
      vehicleByTrip.put(tripId(visit), visit.get("MonitoredVehicleJourney").get("VehicleRef").asText());
    }
    assertNotEquals(vehicleByTrip.get(first.getId()), vehicleByTrip.get(second.getId()));
    for (MonitoredStopVisitStructure visit : v2) {
      assertEquals("v1 and v2 use the same placeholder", vehicleByTrip.get(tripId(visit)),
          visit.getMonitoredVehicleJourney().getVehicleRef().getValue());
    }
  }

  @Test
  public void cancelledTripAndServedTripOfTheSameBusAreBothReturned() throws Exception {
    arrivals("MTA_3", arrival(first, bus(first, 150)), cancelled(second, bus(first, 150)));
    assertEquals("cancelled trip second", 2, v1("MTA_3", true).size());
    assertEquals(2, v2("MTA_3", true).size());

    arrivals("MTA_3", cancelled(first, bus(first, 150)), arrival(second, bus(first, 150)));
    assertEquals("cancelled trip first", 2, v1("MTA_3", true).size());
    assertEquals(2, v2("MTA_3", true).size());
  }

  @Test
  public void servedTripsOfTheSameBusAreReturnedOnce() throws Exception {
    arrivals("MTA_3", arrival(first, bus(first, 150)), arrival(second, bus(first, 150)));

    assertEquals(1, v1("MTA_3", true).size());
  }

  @Test
  public void cancelledTripsDoNotUseUpTheVisitLimit() throws Exception {
    TripStatusBean laterBus = bus(first, 0);
    laterBus.setVehicleId("MTA NYCT_2");
    arrivals("MTA_3", cancelled(first, noBus(first, 0)), arrival(second, bus(first, 50)), arrival(second, laterBus));
    maximumStopVisits = "1";

    List<JsonNode> v1 = v1("MTA_3", true);
    assertEquals("the cancelled trip and one bus", 2, v1.size());
    assertEquals(first.getId(), tripId(v1.get(0)));
    assertEquals("MTA NYCT_1", v1.get(1).get("MonitoredVehicleJourney").get("VehicleRef").asText());
    List<MonitoredStopVisitStructure> v2 = v2("MTA_3", true);
    assertEquals("the cancelled trip and one bus", 2, v2.size());
    assertTrue(v2.stream().anyMatch(
        visit -> "MTA NYCT_1".equals(visit.getMonitoredVehicleJourney().getVehicleRef().getValue())));
  }

  @Test
  public void xmlIsWrittenForATripWithoutABus() throws Exception {
    arrivals("MTA_3", cancelled(first, noBus(first, 0)));

    MockHttpServletResponse response = respond("MTA_3", true, "xml", v1Service());
    assertEquals(200, response.getStatus());
    assertTrue(response.getContentAsString(), response.getContentAsString().contains("<VehicleRef>MTA NYCT_"));
  }

  @Test
  public void failureToWriteTheResponseIsAServerError() throws Exception {
    arrivals("MTA_3", arrival(first, bus(first, 150)));
    RealtimeServiceImpl service = v1Service();
    ReflectionTestUtils.setField(service, "_siriXmlSerializer", null);

    assertEquals(500, respond("MTA_3", false, "xml", service).getStatus());
  }

  @Test
  public void recordedAtTimeIsTheResponseTimeWithoutABus() throws Exception {
    arrivals("MTA_3", cancelled(first, noBus(first, 0)));

    assertFalse(v1("MTA_3", true).get(0).get("RecordedAtTime").asText().startsWith("19"));
    assertEquals(now, v2("MTA_3", true).get(0).getRecordedAtTime().toGregorianCalendar().getTimeInMillis());
  }

  @Test
  public void v2CancelledTripKeepsItsOwnTimeAtAStopItWasDueToHavePassed() {
    arrivals("MTA_2", cancelled(first, noBus(first, 350)));

    MonitoredVehicleJourneyStructure journey = v2("MTA_2", true).get(0).getMonitoredVehicleJourney();
    assertEquals(FIRST_START + 200, secondOfDay(journey));
    assertEquals(0, journey.getMonitoredCall().getNumberOfStopsAway().intValue());
  }

  @Test
  public void v2CancelledLoopTripTakesTheVisitStillAhead() {
    StopBean lastStop = tds.getBlockInstance("BLOCK", 0).getBlockConfiguration().getTrips().get(0)
        .getBlockStopTimes().get(4).getStopTime().getStop();
    lastStop.setId("MTA_1"); // the trip ends where it began
    arrivals("MTA_1", cancelled(first, noBus(first, 350)));

    assertEquals(FIRST_START + 500, secondOfDay(v2("MTA_1", true).get(0).getMonitoredVehicleJourney()));
  }

  // ---- requests ----

  private List<JsonNode> v1(String stopId, boolean showCancelled) throws Exception {
    MockHttpServletResponse response = respond(stopId, showCancelled, "json", v1Service());
    assertEquals(200, response.getStatus());
    List<JsonNode> visits = new ArrayList<>();
    JsonNode delivery = new ObjectMapper().readTree(response.getContentAsString())
        .get("Siri").get("ServiceDelivery").get("StopMonitoringDelivery").get(0);
    if (delivery.has("MonitoredStopVisit")) {
      delivery.get("MonitoredStopVisit").forEach(visits::add);
    }
    return visits;
  }

  private MockHttpServletResponse respond(String stopId, boolean showCancelled, String type,
      RealtimeServiceImpl service) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setParameter("OperatorRef", "MTA");
    request.setParameter("MonitoringRef", stopId);
    request.setParameter("showCancelled", Boolean.toString(showCancelled));
    if (maximumStopVisits != null) {
      request.setParameter("MaximumStopVisits", maximumStopVisits);
    }
    MockHttpServletResponse response = new MockHttpServletResponse();
    StopMonitoringAction action = new StopMonitoringAction();
    action._nycTransitDataService = tds;
    ReflectionTestUtils.setField(action, "_realtimeService", service);
    ReflectionTestUtils.setField(action, "_configurationService", mock(ConfigurationService.class));
    action.setServletRequest(request);
    action.setServletResponse(response);
    action.setType(type);
    action.setTime(now);
    action.execute();
    return response;
  }

  private RealtimeServiceImpl v1Service() {
    SiriBuilderServiceHelperImpl helper = new SiriBuilderServiceHelperImpl();
    helper.setNycTransitDataService(tds);
    SiriMonitoredCallBuilderServiceImpl calls = new SiriMonitoredCallBuilderServiceImpl();
    calls.setNycTransitDataService(tds);
    calls.setPresentationService(presentation);
    calls.setSiriBuilderServiceHelper(helper);
    SiriMonitoredVehicleJourneyBuilderServiceImpl journeys = new SiriMonitoredVehicleJourneyBuilderServiceImpl();
    journeys.setNycTransitDataService(tds);
    journeys.setPresentationService(presentation);
    journeys.setMonitoredCallBuilderService(calls);
    journeys.setSiriOnwardCallsBuilderService(mock(SiriOnwardCallsBuilderService.class));
    RealtimeServiceImpl service = new RealtimeServiceImpl();
    service.setPresentationService(presentation);
    service.setConfigurationService(mock(ConfigurationService.class));
    service.setPredictionsSupportService(predictions);
    ReflectionTestUtils.setField(service, "_nycTransitDataService", tds);
    ReflectionTestUtils.setField(service, "_siriMvjBuilderService", journeys);
    return service;
  }

  private List<MonitoredStopVisitStructure> v2(String stopId, boolean showCancelled) {
    Map<Filters, String> filters = new HashMap<>();
    filters.put(Filters.MAX_STOP_VISITS, maximumStopVisits);
    return v2Service().getMonitoredStopVisitsForStop(stopId, 0, DetailLevel.NORMAL, now, new ArrayList<>(),
        filters, false, false, showCancelled);
  }

  private RealtimeServiceV2Impl v2Service() {
    RealtimeServiceV2Impl service = new RealtimeServiceV2Impl();
    service.setNycTransitDataService(tds);
    service.setPresentationService(presentation);
    service.setPredictionsSupportService(predictions);
    return service;
  }

  private static String tripId(JsonNode visit) {
    return visit.get("MonitoredVehicleJourney").get("FramedVehicleJourneyRef").get("DatedVehicleJourneyRef").asText();
  }

  private static String tripId(MonitoredStopVisitStructure visit) {
    return visit.getMonitoredVehicleJourney().getFramedVehicleJourneyRef().getDatedVehicleJourneyRef();
  }

  private static int secondOfDay(MonitoredVehicleJourneyStructure journey) {
    XMLGregorianCalendar aimed = journey.getMonitoredCall().getAimedArrivalTime();
    return aimed.getHour() * 3600 + aimed.getMinute() * 60 + aimed.getSecond();
  }

  // ---- fixtures ----

  private void arrivals(String stopId, ArrivalAndDepartureBean... arrivals) {
    StopBean stop = stop(stopId);
    for (ArrivalAndDepartureBean arrival : arrivals) {
      arrival.setStop(stop);
    }
    when(tds.getStopWithArrivalsAndDepartures(eq(stopId), any(ArrivalsAndDeparturesQueryBean.class)))
        .thenReturn(new StopWithArrivalsAndDeparturesBean(stop, new ArrayList<>(Arrays.asList(arrivals)),
            new ArrayList<>(), new ArrayList<>()));
  }

  private static ArrivalAndDepartureBean arrival(TripBean trip, TripStatusBean status) {
    ArrivalAndDepartureBean arrival = new ArrivalAndDepartureBean();
    arrival.setTrip(trip);
    arrival.setTripStatus(status);
    return arrival;
  }

  private static ArrivalAndDepartureBean cancelled(TripBean trip, TripStatusBean status) {
    ArrivalAndDepartureBean arrival = arrival(trip, status);
    arrival.setStatus(TransitDataConstants.STATUS_CANCELED);
    return arrival;
  }

  private static TripStatusBean bus(TripBean activeTrip, double distanceAlongTrip) {
    TripStatusBean status = status(activeTrip);
    status.setVehicleId("MTA NYCT_1");
    status.setPredicted(true);
    status.setPhase("IN_PROGRESS");
    status.setLastUpdateTime(LAST_UPDATE);
    status.setDistanceAlongTrip(distanceAlongTrip);
    status.setScheduledDistanceAlongTrip(distanceAlongTrip);
    return status;
  }

  private static TripStatusBean noBus(TripBean activeTrip, double scheduledDistanceAlongTrip) {
    TripStatusBean status = status(activeTrip);
    status.setDistanceAlongTrip(Double.NaN);
    status.setScheduledDistanceAlongTrip(scheduledDistanceAlongTrip);
    return status;
  }

  private static TripStatusBean status(TripBean activeTrip) {
    TripStatusBean status = new TripStatusBean();
    status.setActiveTrip(activeTrip);
    status.setLocation(new CoordinatePoint(40.7, -74.0));
    status.setStatus("default");
    status.setServiceDate(LAST_UPDATE);
    status.setTotalDistanceAlongTrip(500);
    return status;
  }

  private static TripBean trip(String id) {
    AgencyBean agency = new AgencyBean();
    agency.setId("MTA NYCT");
    RouteBean.Builder route = RouteBean.builder();
    route.setAgency(agency);
    route.setId("MTA NYCT_ROUTE");
    TripBean trip = new TripBean();
    trip.setId(id);
    trip.setBlockId("BLOCK");
    trip.setDirectionId("0");
    trip.setShapeId("MTA_SHAPE");
    trip.setTripHeadsign("headsign");
    trip.setRoute(route.create());
    return trip;
  }

  private static StopBean stop(String id) {
    StopBean stop = new StopBean();
    stop.setId(id);
    stop.setName("stop " + id);
    stop.setRoutes(new ArrayList<>());
    return stop;
  }

  private static BlockTripBean blockTrip(TripBean trip, double distanceAlongBlock, int start) {
    List<BlockStopTimeBean> stopTimes = new ArrayList<>();
    for (int i = 1; i < 6; i++) {
      StopTimeBean stopTime = new StopTimeBean();
      stopTime.setStop(stop("MTA_" + i));
      stopTime.setArrivalTime(start + 100 * i);
      stopTime.setDepartureTime(start + 100 * i);
      BlockStopTimeBean blockStopTime = new BlockStopTimeBean();
      blockStopTime.setStopTime(stopTime);
      blockStopTime.setDistanceAlongBlock(distanceAlongBlock + 100 * i);
      stopTimes.add(blockStopTime);
    }
    BlockTripBean blockTrip = new BlockTripBean();
    blockTrip.setTrip(trip);
    blockTrip.setDistanceAlongBlock(distanceAlongBlock);
    blockTrip.setBlockStopTimes(stopTimes);
    return blockTrip;
  }
}
