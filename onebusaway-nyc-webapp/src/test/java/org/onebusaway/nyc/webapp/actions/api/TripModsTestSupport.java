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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import org.onebusaway.geospatial.model.EncodedPolylineBean;
import org.onebusaway.nyc.transit_data.services.NycTransitDataService;
import org.onebusaway.nyc.transit_data.util.TripModificationDiffUtil;
import org.onebusaway.transit_data.model.AgencyBean;
import org.onebusaway.transit_data.model.NameBean;
import org.onebusaway.transit_data.model.RouteBean;
import org.onebusaway.transit_data.model.StopBean;
import org.onebusaway.transit_data.model.StopGroupBean;
import org.onebusaway.transit_data.model.StopGroupingBean;
import org.onebusaway.transit_data.model.StopsForRouteBean;
import org.onebusaway.transit_data.model.trip_mods.ShapeModificationDiff;
import org.onebusaway.transit_data.model.trip_mods.StopChangeDiff;
import org.onebusaway.transit_data.model.trip_mods.TripModificationDiff;
import org.onebusaway.transit_data.model.trips.TripBean;

/**
 * Small builders shared by the trip-modification tests in this package.
 */
final class TripModsTestSupport {

  private TripModsTestSupport() {
  }

  static RouteBean route(String id) {
    RouteBean.Builder b = RouteBean.builder();
    AgencyBean agency = new AgencyBean();
    agency.setId("MTA NYCT");
    b.setAgency(agency);
    b.setId(id);
    b.setShortName(id);
    return b.create();
  }

  static StopBean stop(String id, RouteBean... routes) {
    StopBean s = new StopBean();
    s.setId(id);
    s.setName("Stop " + id);
    s.setLat(40.0);
    s.setLon(-73.0);
    s.setDirection("N");
    s.setRoutes(new ArrayList<>(Arrays.asList(routes)));
    return s;
  }

  static TripBean trip(String tripId, RouteBean route, String directionId) {
    TripBean t = new TripBean();
    t.setId(tripId);
    t.setRoute(route);
    t.setDirectionId(directionId);
    return t;
  }

  static StopChangeDiff change(String stopId, StopChangeDiff.ChangeType type) {
    StopChangeDiff c = new StopChangeDiff();
    c.setStopId(stopId);
    c.setChangeType(type);
    return c;
  }

  static TripModificationDiff diff(String tripId, ShapeModificationDiff shape, StopChangeDiff... changes) {
    List<StopChangeDiff> list = changes == null ? null : new ArrayList<>(Arrays.asList(changes));
    return new TripModificationDiff("feed", "entity-" + tripId, tripId, 0L, 0L,
        Collections.emptyMap(), Collections.emptyMap(), list, shape,
        Collections.emptyMap(), Collections.emptyMap());
  }

  /**
   * Makes the mocked TDS answer the by-route lookup the way the real one does:
   * by running the shared grouping over the given diffs and trips. The
   * per-diff getTrip and the fetch-all call are left unstubbed, so tests can
   * verify the webapp no longer makes them.
   */
  static void stubDiffsByDirectionForRoute(NycTransitDataService tds, String serviceDate,
                                          List<TripModificationDiff> diffs, Map<String, TripBean> trips) {
    when(tds.getTripModificationDiffsByDirectionForRoute(anyString(), eq(serviceDate))).thenAnswer(inv ->
        TripModificationDiffUtil.groupByDirectionForRoute(diffs, inv.getArgument(0), trips::get));
  }

  static TripModificationDiff diffWithoutChanges(String tripId) {
    return diff(tripId, null, (StopChangeDiff[]) null);
  }

  static ShapeModificationDiff shape(String prefix, String original, String replacement, String suffix) {
    ShapeModificationDiff s = new ShapeModificationDiff();
    s.setPrefixSegmentPolyline(prefix);
    s.setOriginalSegmentPolyline(original);
    s.setReplacementSegmentPolyline(replacement);
    s.setSuffixSegmentPolyline(suffix);
    return s;
  }

  static StopGroupBean destinationGroup(String directionId, String polyline, String... stopIds) {
    StopGroupBean g = new StopGroupBean();
    g.setId(directionId);
    g.setName(new NameBean("destination", "Dest " + directionId));
    g.setStopIds(new ArrayList<>(Arrays.asList(stopIds)));
    EncodedPolylineBean p = new EncodedPolylineBean();
    p.setPoints(polyline);
    g.setPolylines(new ArrayList<>(Collections.singletonList(p)));
    return g;
  }

  static StopsForRouteBean stopsForRoute(RouteBean route, List<StopBean> stops, StopGroupBean... groups) {
    StopsForRouteBean sfr = new StopsForRouteBean();
    sfr.setRoute(route);
    sfr.setStops(new ArrayList<>(stops));
    StopGroupingBean grouping = new StopGroupingBean();
    grouping.setType("direction");
    grouping.setStopGroups(new ArrayList<>(Arrays.asList(groups)));
    sfr.setStopGroupings(new ArrayList<>(Collections.singletonList(grouping)));
    return sfr;
  }
}
