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
package org.onebusaway.nyc.gtfsrt.controller;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.transit.realtime.GtfsRealtime.FeedHeader;
import com.google.transit.realtime.GtfsRealtime.FeedMessage;
import java.io.IOException;
import org.junit.Before;
import org.junit.Test;
import org.onebusaway.nyc.gtfsrt.service.FeedMessageService;
import org.springframework.mock.web.MockHttpServletResponse;

public class GtfsRealtimeControllerTest {

  private GtfsRealtimeController controller;
  private FeedMessage tripUpdates;
  private FeedMessage vehiclePositions;
  private FeedMessage alerts;
  private MockHttpServletResponse response;

  @Before
  public void setUp() {
    tripUpdates = feed(1L);
    vehiclePositions = feed(2L);
    alerts = feed(3L);

    controller = new GtfsRealtimeController();
    controller.setTripUpdateService(feedService(tripUpdates));
    controller.setVehicleUpdateService(feedService(vehiclePositions));
    controller.setServiceAlertService(feedService(alerts));
    response = new MockHttpServletResponse();
  }

  @Test
  public void tripUpdatesSendsProtobufTypeAndLength() throws IOException {
    controller.getTripUpdates(response, false, null);
    assertBinaryFeed(tripUpdates);
  }

  @Test
  public void vehiclePositionsSendsProtobufTypeAndLength() throws IOException {
    controller.getVehiclePositions(response, false, null);
    assertBinaryFeed(vehiclePositions);
  }

  @Test
  public void alertsSendsProtobufTypeAndLength() throws IOException {
    controller.getAlerts(response, false, null);
    assertBinaryFeed(alerts);
  }

  @Test
  public void debugStillReturnsText() throws IOException {
    controller.getTripUpdates(response, true, null);
    assertEquals(tripUpdates.toString(), response.getContentAsString());
  }

  private void assertBinaryFeed(FeedMessage expected) throws IOException {
    byte[] written = response.getContentAsByteArray();
    assertArrayEquals(expected.toByteArray(), written);
    assertEquals("application/protobuf", response.getContentType());
    assertEquals(written.length, response.getContentLength());
  }

  private static FeedMessage feed(long timestamp) {
    return FeedMessage.newBuilder()
        .setHeader(FeedHeader.newBuilder().setGtfsRealtimeVersion("2.0").setTimestamp(timestamp))
        .build();
  }

  private static FeedMessageService feedService(FeedMessage msg) {
    FeedMessageService service = mock(FeedMessageService.class);
    when(service.getFeedMessage(any())).thenReturn(msg);
    return service;
  }
}
