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
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.onebusaway.nyc.webapp.actions.api.TripModsTestSupport.*;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.codehaus.jackson.JsonNode;
import org.codehaus.jackson.map.ObjectMapper;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.onebusaway.nyc.presentation.service.realtime.RealtimeService;
import org.onebusaway.nyc.transit_data.services.NycTransitDataService;
import org.onebusaway.transit_data.model.ListBean;
import org.onebusaway.transit_data.model.RouteBean;
import org.onebusaway.transit_data.model.StopBean;
import org.onebusaway.transit_data.model.service_alerts.SituationQueryBean;
import org.onebusaway.transit_data.model.trip_mods.StopChangeDiff.ChangeType;
import org.onebusaway.transit_data.model.trip_mods.TripModificationDiff;
import org.onebusaway.transit_data.model.trips.TripBean;

/**
 * Pins the per-direction detourStatus that stop-for-id reports for a stop,
 * given the day's trip modification diffs.
 */
@RunWith(MockitoJUnitRunner.Silent.class)
public class StopForIdActionTest {

  private static final String STOP = "MTA NYCT_S1";

  @Mock
  private NycTransitDataService _tds;

  @Mock
  private RealtimeService _realtimeService;

  @InjectMocks
  private StopForIdAction _action;

  private final RouteBean r1 = route("MTA NYCT_R1");
  private final RouteBean r2 = route("MTA NYCT_R2");

  private final Map<String, TripBean> trips = new HashMap<>();
  private final List<TripModificationDiff> diffs = new ArrayList<>();

  private String today;

  @Before
  public void setUp() {
    today = new SimpleDateFormat("yyyyMMdd").format(new Date());

    StopBean s1 = stop(STOP, r1, r2);
    StopBean s2 = stop("MTA NYCT_S2", r1);
    StopBean s3 = stop("MTA NYCT_S3", r1);

    when(_tds.getStop(STOP)).thenReturn(s1);
    when(_tds.getStopsForRoute(r1.getId())).thenReturn(stopsForRoute(r1, Arrays.asList(s1, s2, s3),
        destinationGroup("0", "r1d0", STOP, s2.getId()),
        destinationGroup("1", "r1d1", STOP, s3.getId())));
    when(_tds.getStopsForRoute(r2.getId())).thenReturn(stopsForRoute(r2, Collections.singletonList(s1),
        destinationGroup("0", "r2d0", STOP),
        destinationGroup("1", "r2d1", "MTA NYCT_S9")));
    when(_tds.stopHasRevenueServiceOnRoute(any(), anyString(), anyString(), anyString())).thenReturn(true);
    when(_tds.stopHasUpcomingScheduledService(any(), anyLong(), anyString(), anyString(), anyString()))
        .thenReturn(true);
    when(_tds.getServiceAlerts(any(SituationQueryBean.class)))
        .thenReturn(new ListBean<>(new ArrayList<>(), false));
    when(_realtimeService.getVehiclesInServiceForStopAndRoute(anyString(), anyString(), anyLong()))
        .thenReturn(false);
    when(_realtimeService.getMonitoredStopVisitsForStop(anyString(), anyInt(), anyLong(), anyBoolean(),
        anyBoolean(), anyBoolean())).thenReturn(new ArrayList<>());

    // Order matters: stop-for-id reports the first ADDED/REMOVED change it meets.
    addDiff(trip("MTA NYCT_T1", r1, "0"), diff("MTA NYCT_T1", null, change(STOP, ChangeType.ADDED)));
    addDiff(trip("MTA NYCT_T2", r1, "0"), diff("MTA NYCT_T2", null, change(STOP, ChangeType.REMOVED)));
    addDiff(trip("MTA NYCT_T3", r2, "0"), diff("MTA NYCT_T3", null, change(STOP, ChangeType.REMOVED)));
    addDiff(trip("MTA NYCT_T4", r1, "1"), diff("MTA NYCT_T4", null, change(s3.getId(), ChangeType.REMOVED)));
    addDiff(null, diff("MTA NYCT_T5", null, change(STOP, ChangeType.REMOVED)));
    addDiff(trip("MTA NYCT_T6", r2, "1"), diff("MTA NYCT_T6", null, change(STOP, ChangeType.ADDED)));
    addDiff(trip("MTA NYCT_T7", r1, "0"), diffWithoutChanges("MTA NYCT_T7"));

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

  private JsonNode run() throws Exception {
    _action.setStopId(STOP);
    assertEquals("success", _action.execute());
    return new ObjectMapper().readTree(_action.getStopMetadata());
  }

  private static Map<String, String> statuses(JsonNode result) {
    Map<String, String> out = new HashMap<>();
    for (JsonNode route : result.get("routesAvailable")) {
      for (JsonNode dir : route.get("directions")) {
        JsonNode status = dir.get("detourStatus");
        out.put(route.get("id").getTextValue() + "/" + dir.get("directionId").getTextValue(),
            status == null || status.isNull() ? null : status.getTextValue());
      }
    }
    return out;
  }

  @Test
  public void detourStatusPerRouteDirection() throws Exception {
    Map<String, String> statuses = statuses(run());

    Map<String, String> expected = new HashMap<>();
    expected.put("MTA NYCT_R1/0", "detour"); // first matching change (ADDED) wins over a later REMOVED
    expected.put("MTA NYCT_R1/1", null);     // only another stop changed
    expected.put("MTA NYCT_R2/0", "removed");
    // MTA NYCT_R2/1 does not serve the stop, so it is not listed
    assertEquals(expected, statuses);
  }

  @Test
  public void oneTripModCallPerRouteAndNoPerDiffTripLookups() throws Exception {
    run();
    verify(_tds, times(1)).getTripModificationDiffsByDirectionForRoute(r1.getId(), today);
    verify(_tds, times(1)).getTripModificationDiffsByDirectionForRoute(r2.getId(), today);
    verify(_tds, never()).getTrip(anyString());
    verify(_tds, never()).getAllTripModificationDiffs(anyString());
    verify(_tds, never()).getAllTripModificationDiffsById(anyString());
  }

  @Test
  public void noDiffsMeansNoStatus() throws Exception {
    diffs.clear();
    Map<String, String> statuses = statuses(run());
    assertEquals(3, statuses.size());
    assertTrue(statuses.values().stream().allMatch(v -> v == null));
  }
}
