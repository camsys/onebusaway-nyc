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

import org.onebusaway.transit_data.model.StopBean;
import org.onebusaway.transit_data.model.blocks.BlockStopTimeBean;
import org.onebusaway.transit_data.model.blocks.BlockTripBean;
import org.onebusaway.transit_data.model.trips.TripStatusBean;
import uk.org.siri.siri.MonitoredCallStructure;
import uk.org.siri.siri.MonitoredVehicleJourneyStructure;
import uk.org.siri.siri.OnwardCallStructure;
import uk.org.siri.siri.ProgressStatusEnumeration;

import java.util.List;
import java.util.Map;

/**
 * Stops the predictions feed marks SKIPPED, which the bus will not serve. A skipped stop has no
 * predicted times, which would show as "now", so the call builders give it no expected times and mark
 * it CANCELLED. Vehicle monitoring drops skipped onward calls; stop monitoring also hides a visit
 * whose own stop is skipped. A stop monitoring request with showCancelled keeps both, still marked.
 * Without showCancelled nothing else marks a call CANCELLED, so the mark identifies a skipped call.
 * SiriSupportV2 does the same for SIRI v2.
 */
public final class SkippedStopSupport {

    private SkippedStopSupport() {
    }

    public static boolean isSkipped(SiriSupportPredictionTimepointRecord prediction) {
        return prediction != null && prediction.getTimepointPredictionRecord().isSkipped();
    }

    /**
     * The monitored call's stop in vehicle monitoring: the vehicle's next stop, or the first stop after
     * it that is not skipped. The next stop stands when every stop left on the trip is skipped.
     */
    public static StopBean nextServedStop(TripStatusBean vehicle, String tripId, List<BlockTripBean> blockTrips,
            Map<String, SiriSupportPredictionTimepointRecord> predictions) {
        StopBean nextStop = vehicle.getNextStop();
        if (nextStop == null || predictions == null || !isSkipped(predictions, tripId, nextStop)) {
            return nextStop;
        }
        for (BlockTripBean blockTrip : blockTrips) {
            if (!blockTrip.getTrip().getId().equals(tripId)) {
                continue;
            }
            double vehicleAlongBlock = blockTrip.getDistanceAlongBlock() + vehicle.getDistanceAlongTrip();
            boolean reachedNextStop = false;
            for (BlockStopTimeBean stopTime : blockTrip.getBlockStopTimes()) {
                StopBean stop = stopTime.getStopTime().getStop();
                // a trip can visit a stop twice: only the visit ahead of the bus counts
                reachedNextStop |= stopTime.getDistanceAlongBlock() >= vehicleAlongBlock
                        && stop.getId().equals(nextStop.getId());
                if (reachedNextStop && !isSkipped(predictions, tripId, stop)) {
                    return stop;
                }
            }
        }
        return nextStop;
    }

    private static boolean isSkipped(Map<String, SiriSupportPredictionTimepointRecord> predictions, String tripId,
            StopBean stop) {
        return isSkipped(predictions.get(SiriSupportPredictionTimepointRecord.convertTripAndStopToKey(tripId, stop.getId())));
    }

    public static void markSkipped(OnwardCallStructure call) {
        call.setArrivalStatus(ProgressStatusEnumeration.CANCELLED);
        call.setDepartureStatus(ProgressStatusEnumeration.CANCELLED);
    }

    public static void markSkipped(MonitoredCallStructure call) {
        call.setArrivalStatus(ProgressStatusEnumeration.CANCELLED);
        call.setDepartureStatus(ProgressStatusEnumeration.CANCELLED);
    }

    public static boolean hasSkippedMonitoredCall(MonitoredVehicleJourneyStructure journey) {
        return journey != null && journey.getMonitoredCall() != null
                && journey.getMonitoredCall().getArrivalStatus() == ProgressStatusEnumeration.CANCELLED;
    }

    public static void removeSkippedOnwardCalls(MonitoredVehicleJourneyStructure journey) {
        if (journey == null || journey.getOnwardCalls() == null) {
            return;
        }
        journey.getOnwardCalls().getOnwardCall()
                .removeIf(call -> call.getArrivalStatus() == ProgressStatusEnumeration.CANCELLED);
    }
}
