/**
 * Copyright (C) 2026 Metropolitan Transportation Authority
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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.onebusaway.geospatial.model.CoordinatePoint;
import org.onebusaway.gtfs.model.AgencyAndId;
import org.onebusaway.nyc.presentation.impl.realtime.siri.OnwardCallsMode;
import org.onebusaway.nyc.presentation.impl.realtime.siri.SiriBuilderServiceHelperImpl;
import org.onebusaway.nyc.presentation.impl.realtime.siri.SiriMonitoredCallBuilderServiceImpl;
import org.onebusaway.nyc.presentation.impl.realtime.siri.SiriMonitoredVehicleJourneyBuilderServiceImpl;
import org.onebusaway.nyc.presentation.service.realtime.PresentationService;
import org.onebusaway.nyc.presentation.service.realtime.siri.SiriMonitoredVehicleJourneyBuilderService;
import org.onebusaway.nyc.presentation.service.realtime.siri.SiriOnwardCallsBuilderService;
import org.onebusaway.nyc.siri.support.SiriTripDetourStatusExtension;
import org.onebusaway.nyc.transit_data.services.NycTransitDataService;
import org.onebusaway.nyc.transit_data.util.TripModificationDiffUtil;
import org.onebusaway.transit_data.model.AgencyBean;
import org.onebusaway.transit_data.model.RouteBean;
import org.onebusaway.transit_data.model.StopBean;
import org.onebusaway.transit_data.model.blocks.BlockConfigurationBean;
import org.onebusaway.transit_data.model.blocks.BlockInstanceBean;
import org.onebusaway.transit_data.model.blocks.BlockStopTimeBean;
import org.onebusaway.transit_data.model.blocks.BlockTripBean;
import org.onebusaway.transit_data.model.schedule.StopTimeBean;
import org.onebusaway.transit_data.model.trip_mods.ShapeModificationDiff;
import org.onebusaway.transit_data.model.trip_mods.StopChangeDiff;
import org.onebusaway.transit_data.model.trip_mods.StopChangeDiff.ChangeType;
import org.onebusaway.transit_data.model.trip_mods.TripModificationDiff;
import org.onebusaway.transit_data.model.trips.TripBean;
import org.onebusaway.transit_data.model.trips.TripDetailsBean;
import org.onebusaway.transit_data.model.trips.TripForVehicleQueryBean;
import org.onebusaway.transit_data.model.trips.TripStatusBean;

import uk.org.siri.siri.VehicleActivityStructure;

/**
 * Pins how the SIRI builders use a trip's modification diff: the stop change
 * map handed to the call builders, and the trip-level detour extension.
 */
public class TripModificationSiriTest {

  private static final String TRIP_ID = "MTA NYCT_TRIP";

  private NycTransitDataService _tds;

  @Before
  public void setUp() {
    _tds = mock(NycTransitDataService.class);
  }

  private static StopChangeDiff change(String stopId, ChangeType type) {
    StopChangeDiff c = new StopChangeDiff();
    c.setStopId(stopId);
    c.setChangeType(type);
    return c;
  }

  private static TripModificationDiff diff(List<StopChangeDiff> changes) {
    ShapeModificationDiff shape = new ShapeModificationDiff();
    shape.setReplacementSegmentPolyline("repl");
    return new TripModificationDiff("feed", "entity", TRIP_ID, 0L, 0L,
        Collections.emptyMap(), Collections.emptyMap(), changes, shape,
        Collections.emptyMap(), Collections.emptyMap());
  }

  // Answer the way the real TDS does: the full diff with shapes and stop-time maps stripped.
  private void stubDiff(TripModificationDiff diff) {
    when(_tds.getTripModificationDiffStopChangesOnly(any(AgencyAndId.class), anyString()))
        .thenReturn(TripModificationDiffUtil.withStopChangesOnly(diff));
  }

  private void verifyNoFullDiffFetch() {
    verify(_tds, never()).getTripModificationDiff(any(AgencyAndId.class), anyString());
    verify(_tds, never()).getAllTripModificationDiffs(anyString());
    verify(_tds, never()).getAllTripModificationDiffsById(anyString());
  }

  private static TripBean trip() {
    RouteBean.Builder rb = RouteBean.builder();
    rb.setAgency(new AgencyBean());
    rb.setId("MTA NYCT_R1");
    TripBean t = new TripBean();
    t.setId(TRIP_ID);
    t.setRoute(rb.create());
    t.setBlockId("BLOCK");
    return t;
  }

  private static TripStatusBean status(TripBean trip) {
    StopBean next = new StopBean();
    next.setId("3");
    TripStatusBean s = new TripStatusBean();
    s.setLocation(new CoordinatePoint(40.0, -73.0));
    s.setPhase("IN_PROGRESS");
    s.setActiveTrip(trip);
    s.setStatus("normal");
    s.setDistanceAlongTrip(250);
    s.setVehicleId("MTA NYCT_1");
    s.setNextStop(next);
    s.setServiceDate(1765000000000L);
    return s;
  }

  // ---- stop change map passed to the monitored/onward call builders ----

  @SuppressWarnings("unchecked")
  private Map<String, ChangeType> captureStopChangeMap() {
    TripBean trip = trip();

    BlockTripBean blockTrip = new BlockTripBean();
    blockTrip.setTrip(trip);
    List<BlockStopTimeBean> stopTimes = new ArrayList<>();
    for (int i = 1; i < 6; i++) {
      StopBean stop = new StopBean();
      stop.setId(Integer.toString(i));
      StopTimeBean st = new StopTimeBean();
      st.setArrivalTime(100 * i);
      st.setDepartureTime(100 * i);
      st.setStop(stop);
      BlockStopTimeBean bst = new BlockStopTimeBean();
      bst.setDistanceAlongBlock(100 * i);
      bst.setStopTime(st);
      stopTimes.add(bst);
    }
    blockTrip.setBlockStopTimes(stopTimes);
    BlockConfigurationBean config = new BlockConfigurationBean();
    config.setBlockId("BLOCK");
    config.setTrips(Collections.singletonList(blockTrip));
    BlockInstanceBean blockInstance = new BlockInstanceBean();
    blockInstance.setBlockConfiguration(config);
    when(_tds.getBlockInstance(eq("BLOCK"), anyLong())).thenReturn(blockInstance);

    PresentationService presentation = mock(PresentationService.class);
    when(presentation.hasFormalBlockLevelMatch(any(TripStatusBean.class))).thenReturn(true);
    when(presentation.isOnDetour(any(TripStatusBean.class))).thenReturn(false);
    SiriOnwardCallsBuilderService onward = mock(SiriOnwardCallsBuilderService.class);

    SiriBuilderServiceHelperImpl helper = new SiriBuilderServiceHelperImpl();
    helper.setNycTransitDataService(_tds);
    SiriMonitoredCallBuilderServiceImpl monitoredCall = new SiriMonitoredCallBuilderServiceImpl();
    monitoredCall.setNycTransitDataService(_tds);
    monitoredCall.setPresentationService(presentation);
    monitoredCall.setSiriBuilderServiceHelper(helper);

    SiriMonitoredVehicleJourneyBuilderServiceImpl mvj = new SiriMonitoredVehicleJourneyBuilderServiceImpl();
    mvj.setNycTransitDataService(_tds);
    mvj.setPresentationService(presentation);
    mvj.setMonitoredCallBuilderService(monitoredCall);
    mvj.setSiriOnwardCallsBuilderService(onward);

    StopBean callStop = new StopBean();
    callStop.setId("1");
    mvj.makeMonitoredVehicleJourney(trip, status(trip), callStop, Collections.emptyMap(),
        OnwardCallsMode.VEHICLE_MONITORING, 0, System.currentTimeMillis(),
        Boolean.FALSE, Boolean.FALSE, Boolean.FALSE, new HashSet<>());

    ArgumentCaptor<Map> captor = ArgumentCaptor.forClass(Map.class);
    verify(onward).makeOnwardCalls(any(BlockInstanceBean.class), any(TripBean.class),
        any(TripStatusBean.class), any(OnwardCallsMode.class), anyMap(), anyInt(), anyBoolean(),
        anyLong(), captor.capture());
    return captor.getValue();
  }

  @Test
  public void stopChangeMapFromDiff() {
    // later entries for the same stop overwrite earlier ones
    stubDiff(diff(Arrays.asList(
        change("2", ChangeType.ADDED),
        change("3", ChangeType.REMOVED),
        change("4", ChangeType.TIME_CHANGED),
        change("2", ChangeType.UNCHANGED))));

    Map<String, ChangeType> expected = new HashMap<>();
    expected.put("2", ChangeType.UNCHANGED);
    expected.put("3", ChangeType.REMOVED);
    expected.put("4", ChangeType.TIME_CHANGED);
    assertEquals(expected, captureStopChangeMap());

    verify(_tds, times(1)).getTripModificationDiffStopChangesOnly(
        eq(AgencyAndId.convertFromString(TRIP_ID)), anyString());
    verifyNoFullDiffFetch();
  }

  @Test
  public void stopChangesOnlyCopyDropsShapesAndStopTimes() {
    List<StopChangeDiff> changes = Arrays.asList(change("2", ChangeType.ADDED));
    TripModificationDiff full = diff(changes);
    TripModificationDiff slim = TripModificationDiffUtil.withStopChangesOnly(full);

    assertEquals(full.getFeedId(), slim.getFeedId());
    assertEquals(full.getEntityId(), slim.getEntityId());
    assertEquals(full.getTripId(), slim.getTripId());
    assertEquals(full.getEffectiveServiceDate(), slim.getEffectiveServiceDate());
    assertEquals(full.getLastUpdated(), slim.getLastUpdated());
    assertEquals(changes, slim.getChanges());
    assertNull(slim.getShapeDiff());
    assertNull(slim.getOriginalStopTimes());
    assertNull(slim.getModifiedStopTimes());
    assertNull(slim.getRemovedBySequence());
    assertNull(slim.getAddedBySequence());
    assertNull(TripModificationDiffUtil.withStopChangesOnly(null));
    assertNull(TripModificationDiffUtil.withStopChangesOnly(diff(null)).getChanges());
  }

  @Test
  public void stopChangeMapEmptyWithoutDiff() {
    stubDiff(null);
    assertTrue(captureStopChangeMap().isEmpty());
  }

  @Test
  public void stopChangeMapEmptyWhenDiffHasNoChanges() {
    stubDiff(diff(null));
    assertTrue(captureStopChangeMap().isEmpty());
  }

  // ---- trip-level detour extension on vehicle monitoring ----

  private VehicleActivityStructure vehicleActivity() {
    TripBean trip = trip();
    TripDetailsBean details = new TripDetailsBean();
    details.setTrip(trip);
    details.setStatus(status(trip));
    when(_tds.getTripDetailsForVehicleAndTime(any(TripForVehicleQueryBean.class))).thenReturn(details);

    PresentationService presentation = mock(PresentationService.class);
    when(presentation.include(any(TripStatusBean.class))).thenReturn(true);
    when(presentation.useTimePredictionsIfAvailable()).thenReturn(false);

    RealtimeServiceImpl realtime = new RealtimeServiceImpl();
    realtime.setPresentationService(presentation);
    setField(realtime, "_nycTransitDataService", _tds);
    setField(realtime, "_siriMvjBuilderService", mock(SiriMonitoredVehicleJourneyBuilderService.class));

    return realtime.getVehicleActivityForVehicle("MTA NYCT_1", 0, System.currentTimeMillis(), false, false);
  }

  private static void setField(Object target, String name, Object value) {
    try {
      java.lang.reflect.Field f = target.getClass().getDeclaredField(name);
      f.setAccessible(true);
      f.set(target, value);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  @Test
  public void detourExtensionWhenDiffExists() {
    stubDiff(diff(null));
    VehicleActivityStructure activity = vehicleActivity();
    SiriTripDetourStatusExtension ext = (SiriTripDetourStatusExtension) activity.getExtensions().getAny();
    assertTrue(ext.isDetour());
    verify(_tds, times(1)).getTripModificationDiffStopChangesOnly(any(AgencyAndId.class), anyString());
    verifyNoFullDiffFetch();
  }

  @Test
  public void noDetourExtensionWithoutDiff() {
    stubDiff(null);
    assertNull(vehicleActivity().getExtensions());
    verifyNoFullDiffFetch();
  }
}
