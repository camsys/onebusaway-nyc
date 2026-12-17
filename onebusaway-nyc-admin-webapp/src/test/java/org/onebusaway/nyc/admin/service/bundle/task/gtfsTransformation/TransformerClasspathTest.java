/**
 * Copyright (C) 2026 Cambridge Systematics, Inc.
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

package org.onebusaway.nyc.admin.service.bundle.task.gtfsTransformation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.List;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.onebusaway.collections.beans.PropertyPathExpression;
import org.onebusaway.gtfs_transformer.GtfsTransformer;
import org.slf4j.LoggerFactory;

/**
 * Guards OBANYC-4342: admin must not ship the onebusaway-gtfs-transformer-cli fat jar, and the
 * transformer must still work without it.
 *
 * <p>The cli jar used to be the only source of {@code org.onebusaway.collections.beans} on admin's
 * classpath, which the transformer's property matches and {@code TransformFactory} need. These
 * tests fail if the cli jar comes back, or if removing it leaves those classes missing.
 */
public class TransformerClasspathTest {

  @Rule
  public TemporaryFolder folder = new TemporaryFolder();

  /**
   * The cli jar's only class of its own is the command-line entry point, so its absence proves
   * the jar is off the classpath.
   */
  @Test
  public void cliFatJarIsNotOnTheClasspath() {
    try {
      Class.forName("org.onebusaway.gtfs_transformer.GtfsTransformerMain");
      fail("onebusaway-gtfs-transformer-cli is back on admin's classpath");
    } catch (ClassNotFoundException expected) {
      // expected: the exclusion on onebusaway-transit-data-federation-builder is in place
    }
  }

  /**
   * The beans classes must come from the real onebusaway-collections jar (1.2.x), not a bundled
   * copy inside another jar.
   */
  @Test
  public void beansClassesComeFromOnebusawayCollections() {
    String location = PropertyPathExpression.class.getProtectionDomain().getCodeSource()
        .getLocation().getPath();
    assertTrue("PropertyPathExpression loaded from " + location,
        new File(location).getName().startsWith("onebusaway-collections-1.2."));
  }

  /**
   * Runs a real match-and-update transform, the same kind the bundle build uses, end to end.
   * Without the beans classes this throws NoClassDefFoundError.
   */
  @Test
  public void matchAndUpdateTransformRuns() throws Exception {
    File in = folder.newFolder("gtfs-in");
    File out = folder.newFolder("gtfs-out");
    write(in, "agency.txt",
        "agency_id,agency_name,agency_url,agency_timezone\n"
            + "MTA NYCT,MTA New York City Transit,http://www.mta.info,America/New_York\n");
    write(in, "routes.txt",
        "route_id,agency_id,route_short_name,route_long_name,route_type\n"
            + "B63,MTA NYCT,B63,Fifth Avenue,3\n"
            + "B61,MTA NYCT,B61,Downtown Brooklyn,3\n");
    // the reader requires these files to exist; header-only is enough for a routes transform
    write(in, "stops.txt", "stop_id,stop_name,stop_lat,stop_lon\n");
    write(in, "trips.txt", "route_id,service_id,trip_id\n");
    write(in, "stop_times.txt", "trip_id,arrival_time,departure_time,stop_id,stop_sequence\n");

    GtfsTransformer transformer = new GtfsTransformer();
    transformer.setGtfsInputDirectories(Collections.singletonList(in));
    transformer.setOutputDirectory(out);
    transformer.getTransformFactory().addModificationsFromString(
        "{\"op\":\"update\", \"match\":{\"file\":\"routes.txt\", \"route_short_name\":\"B63\"},"
            + " \"update\":{\"route_long_name\":\"Fifth Avenue Updated\"}}");
    transformer.run();

    List<String> routes = Files.readAllLines(new File(out, "routes.txt").toPath(),
        StandardCharsets.UTF_8);
    // the writer picks its own column order (agency_id first), so match on the id column value
    String b63 = routes.stream().filter(l -> l.contains(",B63,")).findFirst().orElse("");
    String b61 = routes.stream().filter(l -> l.contains(",B61,")).findFirst().orElse("");
    assertTrue("B63 not updated: " + routes, b63.contains("Fifth Avenue Updated"));
    assertFalse("B61 should not match: " + routes, b61.contains("Updated"));
    assertEquals("header + 2 routes", 3, routes.size());
  }

  private static void write(File dir, String name, String content) throws IOException {
    Files.write(new File(dir, name).toPath(), content.getBytes(StandardCharsets.UTF_8));
  }

  /**
   * slf4j-simple must stay excluded. With two SLF4J bindings, SLF4J picks whichever one Tomcat
   * loads first, and slf4j-simple ignores log4j2.xml. The test classpath order is fixed, so the
   * binding check alone would pass even with slf4j-simple present; the class check catches it.
   */
  @Test
  public void slf4jBindsOnlyToLog4j2() {
    try {
      Class.forName("org.slf4j.impl.SimpleLoggerFactory");
      fail("slf4j-simple is back on admin's classpath");
    } catch (ClassNotFoundException expected) {
      // expected: the exclusion on onebusaway-transit-data-federation-builder is in place
    }
    assertEquals("org.apache.logging.slf4j.Log4jLoggerFactory",
        LoggerFactory.getILoggerFactory().getClass().getName());
  }
}
