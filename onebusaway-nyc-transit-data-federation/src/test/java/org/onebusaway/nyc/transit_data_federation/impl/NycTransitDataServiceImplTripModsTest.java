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
package org.onebusaway.nyc.transit_data_federation.impl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.onebusaway.gtfs.model.AgencyAndId;
import org.onebusaway.nyc.transit_data_federation.services.bundle.BundleManagementService;
import org.onebusaway.transit_data.model.RouteBean;
import org.onebusaway.transit_data.model.trip_mods.ShapeModificationDiff;
import org.onebusaway.transit_data.model.trip_mods.StopChangeDiff;
import org.onebusaway.transit_data.model.trip_mods.TripModificationDiff;
import org.onebusaway.transit_data.model.trips.TripBean;
import org.onebusaway.transit_data_federation.impl.federated.TransitDataServiceTemplateImpl;

@RunWith(MockitoJUnitRunner.Silent.class)
public class NycTransitDataServiceImplTripModsTest {

  @Mock
  private TransitDataServiceTemplateImpl _template;

  @Mock
  private BundleManagementService _bundleManagementService;

  @InjectMocks
  private NycTransitDataServiceImpl _service;

  private final Map<String, TripBean> trips = new HashMap<>();

  @Before
  public void setUp() {
    when(_bundleManagementService.bundleIsReady()).thenReturn(true);
    when(_template.getTrip(anyString())).thenAnswer(inv -> trips.get(inv.getArgument(0)));
  }

  private static RouteBean route(String id) {
    RouteBean.Builder b = RouteBean.builder();
    b.setId(id);
    return b.create();
  }

  private void trip(String id, String routeId, String directionId) {
    TripBean t = new TripBean();
    t.setId(id);
    t.setRoute(routeId == null ? null : route(routeId));
    t.setDirectionId(directionId);
    trips.put(id, t);
  }

  private static TripModificationDiff diff(String tripId) {
    StopChangeDiff c = new StopChangeDiff();
    c.setStopId("S");
    c.setChangeType(StopChangeDiff.ChangeType.REMOVED);
    return new TripModificationDiff("feed", "e", tripId, 0L, 0L,
        Collections.emptyMap(), Collections.emptyMap(), new ArrayList<>(Collections.singletonList(c)),
        new ShapeModificationDiff(), Collections.emptyMap(), Collections.emptyMap());
  }

  @Test
  public void groupsRouteDiffsByDirectionInOrder() {
    trip("T1", "R1", "0");
    trip("T2", "R2", "0");
    trip("T3", "R1", "1");
    trip("T4", "R1", "0");
    trip("T5", "R1", null);
    trip("T6", null, "0");
    TripModificationDiff d1 = diff("T1"), d2 = diff("T2"), d3 = diff("T3"), d4 = diff("T4"),
        d5 = diff("T5"), d6 = diff("T6"), d7 = diff("UNKNOWN");
    List<TripModificationDiff> all = Arrays.asList(d1, d2, d3, d4, d5, d6, d7);
    when(_template.getAllTripModificationDiffs(LocalDate.of(2026, 12, 15))).thenReturn(all);

    Map<String, List<TripModificationDiff>> byDir =
        _service.getTripModificationDiffsByDirectionForRoute("R1", "20261215");

    assertEquals(2, byDir.size());
    assertEquals(Arrays.asList(d1, d4), byDir.get("0"));
    assertEquals(Collections.singletonList(d3), byDir.get("1"));
    // full diffs are returned, shapes included
    assertSame(d1, byDir.get("0").get(0));
    verify(_template, times(1)).getAllTripModificationDiffs(any(LocalDate.class));
  }

  @Test
  public void nullRouteOrNoDiffsGivesEmptyMap() {
    when(_template.getAllTripModificationDiffs(any(LocalDate.class))).thenReturn(null);
    assertTrue(_service.getTripModificationDiffsByDirectionForRoute("R1", "20261215").isEmpty());
    assertTrue(_service.getTripModificationDiffsByDirectionForRoute(null, "20261215").isEmpty());
  }

  @Test
  public void stopChangesOnlyStripsShapesAndKeepsNullSemantics() {
    AgencyAndId tripId = AgencyAndId.convertFromString("MTA NYCT_T1");
    TripModificationDiff full = diff("MTA NYCT_T1");
    when(_template.getTripModificationDiffs(tripId, null)).thenReturn(Optional.of(full));

    TripModificationDiff slim = _service.getTripModificationDiffStopChangesOnly(tripId, "20261215");
    assertEquals(full.getFeedId(), slim.getFeedId());
    assertEquals(full.getEntityId(), slim.getEntityId());
    assertEquals(full.getTripId(), slim.getTripId());
    assertEquals(full.getEffectiveServiceDate(), slim.getEffectiveServiceDate());
    assertEquals(full.getLastUpdated(), slim.getLastUpdated());
    assertEquals(full.getChanges(), slim.getChanges());
    assertNull(slim.getShapeDiff());
    assertNull(slim.getOriginalStopTimes());
    assertNull(slim.getModifiedStopTimes());
    assertNull(slim.getRemovedBySequence());
    assertNull(slim.getAddedBySequence());

    AgencyAndId noChanges = AgencyAndId.convertFromString("MTA NYCT_T3");
    when(_template.getTripModificationDiffs(noChanges, null)).thenReturn(Optional.of(
        new TripModificationDiff("feed", "e", "MTA NYCT_T3", 0L, 0L, null, null, null, null, null, null)));
    assertNull(_service.getTripModificationDiffStopChangesOnly(noChanges, "20261215").getChanges());

    AgencyAndId other = AgencyAndId.convertFromString("MTA NYCT_T2");
    when(_template.getTripModificationDiffs(other, null)).thenReturn(Optional.empty());
    assertNull(_service.getTripModificationDiffStopChangesOnly(other, "20261215"));
    verify(_template, never()).getAllTripModificationDiffs(any(LocalDate.class));
  }
}
