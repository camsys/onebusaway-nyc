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
package org.onebusaway.nyc.transit_data.services;

import java.util.*;

import org.onebusaway.gtfs.model.AgencyAndId;
import org.onebusaway.gtfs.model.calendar.ServiceDate;
import org.onebusaway.realtime.api.TimepointPredictionRecord;
import org.onebusaway.transit_data.model.ListBean;
import org.onebusaway.transit_data.model.trip_mods.TripModificationDiff;
import org.onebusaway.transit_data.model.trips.CancelledTripBean;
import org.onebusaway.transit_data.model.trips.TripStatusBean;
import org.onebusaway.transit_data.services.TransitDataService;

/**
 * Extensions to the OBA TransitDataService that power NYC-specific UI features.
 * 
 * This has been merged into the TransitDataService.  Keeping for ease of integration. 
 * 
 * @author jmaki
 *
 */
public interface NycTransitDataService extends TransitDataService {
	public Collection<TimepointPredictionRecord> getPredictionRecordsForVehicleAndTripStatus(String vehicleId,
																					   TripStatusBean tripStatus);

	public Collection<TimepointPredictionRecord> getPredictionRecordsForVehicleAndTrip(String vehicleId,
																				 String tripId);
	
	  /**
	   * Given a stop, route, and direction, test if that stop has revenue service
	   * on the given route in the given direction.
	   * 
	   * @param agencyId    Agency ID of stop; used only for routing requests
	   *                    to federated backends
	   * @param stopId      Agency-and-ID of stop being tested
	   * @param routeId     Agency-and-ID of route to filter for
	   * @param directionId Direction ID to filter for
	   * @return true if the stop being tested ever permits boarding or alighting
	   *         from the specified route in the specified direction in the 
	   *         currently-loaded bundle; false otherwise
	   */
	  public Boolean stopHasRevenueServiceOnRoute(String agencyId, String stopId,
	                String routeId, String directionId);
	  
	  /**
	   * Given a stop, test if that stop has revenue service.
	   * 
	   * @param agencyId Agency ID of stop; used only for routing requests
	   *                 to federated backends
	   * @param stopId   Agency-and-ID of stop being tested
	   * @return true if the stop being tested ever permits boarding or alighting
	   *         from any route in any direction in the currently-loaded bundle;
	   *         false otherwise
	   */
	  public Boolean stopHasRevenueService(String agencyId, String stopId);

	boolean isTripCancelled(AgencyAndId tripId);

	ListBean<CancelledTripBean> getAllCancelledTrips();

	void overrideCancelledTrips(List<CancelledTripBean> beans);

	boolean isVehicleStroller(AgencyAndId vehicleId);

	Set<AgencyAndId> getAllStrollerVehicles();

	void overrideStrollerVehicles(List<AgencyAndId> busIds);

	/**
	 * set of methods to check if route is of type express
	 */
	boolean isRouteExpress(AgencyAndId routeId);

	Set<AgencyAndId> getExpressRoutes();

	void blockUntilBundleIsReady();

	Collection<TripModificationDiff> getAllTripModificationDiffs(String serviceDate);

	TripModificationDiff getTripModificationDiff(AgencyAndId tripId, String serviceDate);

	Map<AgencyAndId, TripModificationDiff> getAllTripModificationDiffsById(String serviceDate);

	/**
	 * The trip modification diffs for one route on a service date, grouped by
	 * the direction id of each diff's trip. Diffs whose trip isn't found or has
	 * no direction id are left out. Within a direction, diffs keep the order of
	 * {@link #getAllTripModificationDiffs(String)}.
	 *
	 * Lets remote callers filter by route without one getTrip call per diff.
	 *
	 * @param routeId     Agency-and-ID of the route
	 * @param serviceDate yyyyMMdd
	 * @return directionId to diffs; empty if none
	 */
	Map<String, List<TripModificationDiff>> getTripModificationDiffsByDirectionForRoute(String routeId,
																						String serviceDate);

	/**
	 * Same lookup as {@link #getTripModificationDiff(AgencyAndId, String)}, but
	 * the returned diff carries only its ids, dates and stop changes. The shape
	 * diff and the stop-time snapshot maps are null. For callers that only need
	 * to know whether a trip is modified and which stops changed.
	 */
	TripModificationDiff getTripModificationDiffStopChangesOnly(AgencyAndId tripId, String serviceDate);

	Map<String, TimepointPredictionRecord> getPredictionRecordsForVehicleAndTripByStopId(String vehicleId, String tripId);
}
