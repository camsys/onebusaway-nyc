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

package org.onebusaway.nyc.transit_data_manager.siri;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.core.Response;

import org.glassfish.jersey.internal.MapPropertiesDelegate;
import org.glassfish.jersey.server.ApplicationHandler;
import org.glassfish.jersey.server.ContainerRequest;
import org.glassfish.jersey.server.ContainerResponse;
import org.glassfish.jersey.server.ResourceConfig;
import org.junit.Test;
import org.springframework.context.support.GenericApplicationContext;

/**
 * Checks that Jersey can write {@link SituationExchangeResults} as XML, the
 * way {@link SituationExchangeResource#handlePost(String)} returns it.
 *
 * Why: from Jersey 2.3x on, jersey-server no longer brings in
 * jersey-media-jaxb at runtime. Without it Jersey has no XML writer, the
 * service-alert POST answers 500 "MessageBodyWriter not found" and the
 * caller fails to parse the reply. This runs Jersey in memory (no server,
 * no Spring) so it fails fast if that dependency drops out again.
 */
public class SituationExchangeResultsXmlTest {

  /**
   * Minimal stand-in for SituationExchangeResource: same @Produces and same
   * return type, without the SIRI service wiring the real resource needs.
   */
  @Path("/siri/situation-exchange")
  public static class XmlResultsResource {
    @POST
    @Produces("application/xml")
    public Response post() {
      SituationExchangeResults results = new SituationExchangeResults();
      DeliveryResult delivery = new DeliveryResult();
      results.getDelivery().add(delivery);
      results.countPtSituationElementResult(delivery, "MTA NYCT_alert-1",
          SituationExchangeResults.ADDED);
      return Response.ok(results).build();
    }
  }

  @Test
  public void writesSituationExchangeResultsAsXml() throws Exception {
    // jersey-spring5 is on the classpath and otherwise looks for
    // applicationContext.xml; an empty context keeps Spring out of the test.
    GenericApplicationContext spring = new GenericApplicationContext();
    spring.refresh();
    ApplicationHandler handler = new ApplicationHandler(
        new ResourceConfig(XmlResultsResource.class)
            .property("contextConfig", spring));

    ContainerRequest request = new ContainerRequest(
        URI.create("http://localhost/"),
        URI.create("http://localhost/siri/situation-exchange"),
        "POST", null, new MapPropertiesDelegate(), handler.getConfiguration());
    request.header("Accept", "application/xml");

    ByteArrayOutputStream body = new ByteArrayOutputStream();
    ContainerResponse response = handler.apply(request, body).get();
    String xml = new String(body.toByteArray(), StandardCharsets.UTF_8);

    // 500 here means Jersey found no XML writer (jersey-media-jaxb missing).
    assertEquals("status, body: " + xml, 200, response.getStatus());
    assertTrue(xml, xml.startsWith("<?xml"));
    assertTrue(xml, xml.contains("<situationExchangeResults>"));
    assertTrue(xml, xml.contains("<status>OK</status>"));
    assertTrue(xml, xml.contains("<id>MTA NYCT_alert-1</id>"));
    assertTrue(xml, xml.contains("<result>added</result>"));
  }
}
