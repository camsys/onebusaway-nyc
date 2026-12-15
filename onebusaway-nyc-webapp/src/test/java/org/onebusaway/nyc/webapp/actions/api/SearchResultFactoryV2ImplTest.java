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
package org.onebusaway.nyc.webapp.actions.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.onebusaway.nyc.webapp.actions.api.TripModsTestSupport.*;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.Before;
import org.junit.Test;
import org.onebusaway.nyc.presentation.service.realtime.RealtimeService;
import org.onebusaway.nyc.presentation.service.search.SearchService;
import org.onebusaway.nyc.transit_data.services.NycTransitDataService;
import org.onebusaway.nyc.webapp.actions.api.model.RouteAtStopV2;
import org.onebusaway.nyc.webapp.actions.api.model.RouteDirectionV2;
import org.onebusaway.nyc.webapp.actions.api.model.RouteResultV2;
import org.onebusaway.nyc.webapp.actions.api.model.StopOnRoute;
import org.onebusaway.nyc.webapp.actions.api.model.StopOnRouteV2;
import org.onebusaway.nyc.webapp.actions.api.model.StopResultV2;
import org.onebusaway.transit_data.model.RouteBean;
import org.onebusaway.transit_data.model.StopBean;
import org.onebusaway.transit_data.model.trip_mods.StopChangeDiff.ChangeType;
import org.onebusaway.transit_data.model.trip_mods.TripModificationDiff;
import org.onebusaway.transit_data.model.trips.TripBean;

/**
 * Pins the polylines and per-stop detourStatus that search-v2 returns for
 * route and stop results, given the day's trip modification diffs.
 */
public class SearchResultFactoryV2ImplTest {

  private final RouteBean r1 = route("MTA NYCT_R1");
  private final RouteBean r2 = route("MTA NYCT_R2");

  private final StopBean a = stop("MTA NYCT_A", r1, r2);
  private final StopBean b = stop("MTA NYCT_B", r1);
  private final StopBean c = stop("MTA NYCT_C", r1);
  private final StopBean d = stop("MTA NYCT_D", r1);

  private NycTransitDataService _tds;
  private SearchResultFactoryV2Impl _factory;

  private final Map<String, TripBean> trips = new HashMap<>();
  private final List<TripModificationDiff> diffs = new ArrayList<>();
  private String today;

  @Before
  public void setUp() {
    today = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
    _tds = mock(NycTransitDataService.class);
    RealtimeService realtime = mock(RealtimeService.class);
    _factory = new SearchResultFactoryV2Impl(mock(SearchService.class), _tds, realtime);

    when(_tds.getStopsForRoute(r1.getId())).thenReturn(stopsForRoute(r1, Arrays.asList(a, b, c, d),
        destinationGroup("0", "r1d0", a.getId(), b.getId(), c.getId()),
        destinationGroup("1", "r1d1", c.getId(), d.getId())));
    when(_tds.getStopsForRoute(r2.getId())).thenReturn(stopsForRoute(r2, Collections.singletonList(a),
        destinationGroup("0", "r2d0", a.getId())));
    when(_tds.stopHasRevenueServiceOnRoute(anyString(), anyString(), anyString(), anyString())).thenReturn(true);
    when(_tds.routeHasUpcomingScheduledService(any(), anyLong(), anyString(), anyString())).thenReturn(true);
    when(_tds.stopHasUpcomingScheduledService(any(), anyLong(), anyString(), anyString(), anyString()))
        .thenReturn(false);
    when(realtime.getVehiclesInServiceForRoute(anyString(), anyString(), anyLong())).thenReturn(false);
    when(realtime.getVehiclesInServiceForStopAndRoute(anyString(), anyString(), anyLong())).thenReturn(false);

    addDiff(trip("MTA NYCT_T1", r1, "0"), diff("MTA NYCT_T1", null,
        change(b.getId(), ChangeType.ADDED), change(c.getId(), ChangeType.REMOVED)));
    addDiff(trip("MTA NYCT_T2", r1, "0"), diff("MTA NYCT_T2", shape("pre", "orig", "repl", null),
        change(b.getId(), ChangeType.REMOVED), change(a.getId(), ChangeType.TIME_CHANGED)));
    addDiff(trip("MTA NYCT_T3", r1, "0"), diff("MTA NYCT_T3", shape("pre3", "orig3", "repl3", "suf3")));
    addDiff(trip("MTA NYCT_T4", r2, "0"), diff("MTA NYCT_T4", null, change(a.getId(), ChangeType.REMOVED)));
    addDiff(null, diff("MTA NYCT_T5", shape("x", "x", "x", "x"), change(d.getId(), ChangeType.REMOVED)));
    addDiff(trip("MTA NYCT_T6", r1, null), diff("MTA NYCT_T6", null, change(a.getId(), ChangeType.REMOVED)));
    addDiff(trip("MTA NYCT_T7", r1, "1"), diff("MTA NYCT_T7", null,
        change(c.getId(), ChangeType.ADDED), change(d.getId(), ChangeType.UNCHANGED)));
    addDiff(trip("MTA NYCT_T8", r1, "1"), diffWithoutChanges("MTA NYCT_T8"));

    stubTripModLookups();
  }

  private void addDiff(TripBean trip, TripModificationDiff diff) {
    if (trip != null) {
      trips.put(trip.getId(), trip);
    }
    diffs.add(diff);
  }

  private void stubTripModLookups() {
    stubDiffsByDirectionForRoute(_tds, today, diffs, trips);
  }

  private static List<String> polylines(RouteDirectionV2 dir) {
    return dir.getPolylines().stream()
        .map(p -> p.getLine() + ":" + p.getDetourStatus())
        .collect(Collectors.toList());
  }

  private static Map<String, String> stops(RouteDirectionV2 dir) {
    Map<String, String> out = new LinkedHashMap<>();
    for (StopOnRoute s : dir.getStops()) {
      out.put(s.getId(), ((StopOnRouteV2) s).getDetourStatus());
    }
    return out;
  }

  private static Map<String, String> map(String... kv) {
    Map<String, String> m = new LinkedHashMap<>();
    for (int i = 0; i < kv.length; i += 2) {
      m.put(kv[i], kv[i + 1]);
    }
    return m;
  }

  private void assertR1Directions(List<RouteDirectionV2> dirs) {
    assertEquals(2, dirs.size());

    RouteDirectionV2 d0 = dirs.get(0);
    assertEquals("0", d0.getDirectionId());
    // first diff in this direction that has a shape diff supplies the segments
    assertEquals(Arrays.asList("pre:canonical", "orig:removed", "repl:detour"), polylines(d0));
    assertEquals(map(a.getId(), "canonical", b.getId(), "removed", c.getId(), "removed"), stops(d0));

    RouteDirectionV2 d1 = dirs.get(1);
    assertEquals("1", d1.getDirectionId());
    assertEquals(Collections.singletonList("r1d1:canonical"), polylines(d1));
    assertEquals(map(c.getId(), "detour", d.getId(), "canonical"), stops(d1));
  }

  @Test
  public void routeResult() {
    RouteResultV2 result = (RouteResultV2) _factory.getRouteResult(r1);
    assertEquals(r1.getId(), result.getId());
    assertR1Directions(result.getDirections());
    assertEquals(Boolean.TRUE, result.getDirections().get(0).getHasUpcomingScheduledService());
  }

  @Test
  public void stopResult() {
    StopResultV2 result = (StopResultV2) _factory.getStopResult(a, Collections.emptySet());
    List<RouteAtStopV2> routes = result.getRoutesAvailable();
    assertEquals(2, routes.size());

    assertEquals(r1.getId(), routes.get(0).getId());
    assertR1Directions(routes.get(0).getDirections());
    assertEquals(Boolean.FALSE, routes.get(0).getDirections().get(0).getHasUpcomingScheduledService());
    assertNull(routes.get(0).getDirections().get(1).getHasUpcomingScheduledService());

    assertEquals(r2.getId(), routes.get(1).getId());
    RouteDirectionV2 r2d0 = routes.get(1).getDirections().get(0);
    assertEquals(Collections.singletonList("r2d0:canonical"), polylines(r2d0));
    assertEquals(map(a.getId(), "removed"), stops(r2d0));
  }

  @Test
  public void oneTripModCallPerRoutePerRequest() {
    // One factory serves one search request: a stop result plus route results
    // that repeat its routes, as a lat/lon search does.
    _factory.getStopResult(a, Collections.emptySet());
    _factory.getRouteResult(r1);
    _factory.getRouteResult(r2);
    _factory.getRouteResult(r1);

    verify(_tds, times(1)).getTripModificationDiffsByDirectionForRoute(r1.getId(), today);
    verify(_tds, times(1)).getTripModificationDiffsByDirectionForRoute(r2.getId(), today);
    verify(_tds, never()).getTrip(anyString());
    verify(_tds, never()).getAllTripModificationDiffs(anyString());
    verify(_tds, never()).getAllTripModificationDiffsById(anyString());
  }

  @Test
  public void newFactoryFetchesAgain() {
    _factory.getRouteResult(r1);
    new SearchResultFactoryV2Impl(mock(SearchService.class), _tds, mock(RealtimeService.class)).getRouteResult(r1);
    verify(_tds, times(2)).getTripModificationDiffsByDirectionForRoute(r1.getId(), today);
  }

  @Test
  public void noDiffs() {
    diffs.clear();
    RouteResultV2 result = (RouteResultV2) _factory.getRouteResult(r1);
    RouteDirectionV2 d0 = result.getDirections().get(0);
    assertEquals(Collections.singletonList("r1d0:canonical"), polylines(d0));
    assertEquals(map(a.getId(), "canonical", b.getId(), "canonical", c.getId(), "canonical"), stops(d0));
  }
}
