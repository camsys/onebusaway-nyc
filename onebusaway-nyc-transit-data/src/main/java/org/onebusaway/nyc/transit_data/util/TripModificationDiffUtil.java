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
package org.onebusaway.nyc.transit_data.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.onebusaway.transit_data.model.trip_mods.TripModificationDiff;
import org.onebusaway.transit_data.model.trips.TripBean;

/**
 * Helpers for serving trip modification diffs in the shapes the NYC UI and
 * SIRI code need, so callers don't have to pull every diff and look up each
 * diff's trip over the wire.
 */
public final class TripModificationDiffUtil {

  private TripModificationDiffUtil() {
  }

  /**
   * Keeps the diffs whose trip is on {@code routeId} and has a direction id,
   * and groups them by that direction id. Diffs whose trip can't be found,
   * has no route, or has no direction id are dropped. Within each direction
   * the diffs keep the order they had in {@code diffs}.
   *
   * @return a new map, empty if {@code diffs} or {@code routeId} is null
   */
  public static Map<String, List<TripModificationDiff>> groupByDirectionForRoute(
      Collection<TripModificationDiff> diffs, String routeId, Function<String, TripBean> tripLookup) {
    Map<String, List<TripModificationDiff>> byDirection = new LinkedHashMap<>();
    if (diffs == null || routeId == null) {
      return byDirection;
    }
    for (TripModificationDiff diff : diffs) {
      TripBean trip = tripLookup.apply(diff.getTripId());
      if (trip == null || trip.getRoute() == null || !routeId.equals(trip.getRoute().getId())) {
        continue;
      }
      if (trip.getDirectionId() == null) {
        continue;
      }
      byDirection.computeIfAbsent(trip.getDirectionId(), k -> new ArrayList<>()).add(diff);
    }
    return byDirection;
  }

  /**
   * Copy of {@code diff} that keeps the identifying fields and the stop
   * changes, and leaves out the shape diff and the stop-time snapshot maps
   * (originalStopTimes, modifiedStopTimes, removedBySequence,
   * addedBySequence), which are null in the copy.
   *
   * @return null if {@code diff} is null
   */
  public static TripModificationDiff withStopChangesOnly(TripModificationDiff diff) {
    if (diff == null) {
      return null;
    }
    return new TripModificationDiff(diff.getFeedId(), diff.getEntityId(), diff.getTripId(),
        diff.getEffectiveServiceDate(), diff.getLastUpdated(),
        null, null,
        diff.getChanges() == null ? null : new ArrayList<>(diff.getChanges()),
        null, null, null);
  }
}
