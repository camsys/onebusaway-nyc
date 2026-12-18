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
package org.onebusaway.nyc.gtfsrt.service;

import com.google.transit.realtime.GtfsRealtime;
import org.onebusaway.realtime.api.TimepointPredictionRecord;
import org.onebusaway.transit_data.model.VehicleStatusBean;
import org.onebusaway.transit_data.model.trip_mods.TripModificationDiff;
import org.onebusaway.transit_data.model.trips.CancelledTripBean;
import org.onebusaway.transit_data.model.trips.TripBean;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

/**
 * Convert OBA model classes to GTFS-RT TripUpdate.
 */
public interface TripUpdateFeedBuilder {
    GtfsRealtime.TripUpdate.Builder makeTripUpdate(TripBean trip, VehicleStatusBean vehicle,
                                                   Collection<TimepointPredictionRecord> records, TripModificationDiff tripModificationDiff);

    GtfsRealtime.TripUpdate.Builder makeTripUpdate(TripBean trip, VehicleStatusBean vehicle,
                                                   Collection<TimepointPredictionRecord> records);

    /** A CANCELED trip update whose start_date is the trip's own service date (today if the bean has none). */
    GtfsRealtime.TripUpdate.Builder makeCanceledTrip(TripBean trip, CancelledTripBean cancelled);
}
