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
package org.onebusaway.nyc.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.BeforeClass;
import org.junit.Test;
import org.onebusaway.nyc.sms.impl.SmsExceptionInterceptor;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Guards the wiring of {@link SmsExceptionInterceptor} in struts.xml.
 * <p>
 * Struts' own {@code exception} interceptor sits inside {@code defaultStack}, closer to the action
 * than our interceptor. A catch-all {@code java.lang.Exception} mapping would therefore turn every
 * failure into a result before our interceptor ever sees it, so nothing would be logged. Calling the
 * interceptor directly in a unit test cannot catch that, so these tests read the real struts.xml.
 */
public class StrutsExceptionConfigTest {

  private static final String STRUTS_XML = "src/main/resources/struts.xml";
  private static final String INTERCEPTOR_NAME = "sms-exception";
  private static final String STACK_NAME = "onebusaway-nyc-sms-webapp-stack";

  private static Document struts;

  @BeforeClass
  public static void parseStrutsXml() throws Exception {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    // struts.xml declares a remote DTD; never fetch it during a build
    factory.setValidating(false);
    factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
    struts = factory.newDocumentBuilder().parse(new File(STRUTS_XML));
  }

  @Test
  public void interceptorIsRegisteredWithOurClass() {
    Element interceptor = findByName("interceptor", INTERCEPTOR_NAME);
    assertNotNull("interceptor " + INTERCEPTOR_NAME + " must be registered", interceptor);
    assertEquals(SmsExceptionInterceptor.class.getName(), interceptor.getAttribute("class"));
  }

  /** It must be outermost so it also wraps the Struts exception interceptor and mc-session. */
  @Test
  public void interceptorIsFirstInTheDefaultStack() {
    Element stack = findByName("interceptor-stack", STACK_NAME);
    assertNotNull("stack " + STACK_NAME + " must exist", stack);

    List<Element> refs = childElements(stack, "interceptor-ref");
    assertFalse(refs.isEmpty());
    assertEquals(INTERCEPTOR_NAME, refs.get(0).getAttribute("name"));
  }

  /**
   * Only ServiceException may be mapped. A broader mapping (Exception, RuntimeException, Throwable)
   * would be handled by Struts' exception interceptor first and never reach ours.
   */
  @Test
  public void onlyServiceExceptionIsMapped() {
    NodeList mappings = struts.getElementsByTagName("exception-mapping");
    List<String> mapped = new ArrayList<>();
    for (int i = 0; i < mappings.getLength(); i++) {
      mapped.add(((Element) mappings.item(i)).getAttribute("exception"));
    }

    assertTrue("ServiceException must still be mapped to its existing result",
        mapped.contains("org.onebusaway.exceptions.ServiceException"));
    assertEquals("no catch-all exception mapping may pre-empt the interceptor, found " + mapped, 1,
        mapped.size());
  }

  @Test
  public void serviceExceptionKeepsItsResult() {
    Element mapping = (Element) struts.getElementsByTagName("exception-mapping").item(0);
    assertEquals("ServiceException", mapping.getAttribute("result"));
    assertEquals("/WEB-INF/content/exception.jspx", globalResult("ServiceException"));
  }

  /** The interceptor returns this result name, and it must render the shared safe message page. */
  @Test
  public void genericErrorResultRendersTheSharedErrorPage() {
    assertEquals(SmsExceptionInterceptor.GENERIC_ERROR, "GenericError");
    assertEquals("/WEB-INF/content/exception.jspx", globalResult(SmsExceptionInterceptor.GENERIC_ERROR));
  }

  private static String globalResult(String name) {
    Element results = (Element) struts.getElementsByTagName("global-results").item(0);
    for (Element result : childElements(results, "result")) {
      if (name.equals(result.getAttribute("name"))) {
        return result.getTextContent().trim();
      }
    }
    return null;
  }

  private static Element findByName(String tag, String name) {
    NodeList nodes = struts.getElementsByTagName(tag);
    for (int i = 0; i < nodes.getLength(); i++) {
      Element e = (Element) nodes.item(i);
      if (name.equals(e.getAttribute("name"))) {
        return e;
      }
    }
    return null;
  }

  private static List<Element> childElements(Element parent, String tag) {
    List<Element> out = new ArrayList<>();
    NodeList children = parent.getChildNodes();
    for (int i = 0; i < children.getLength(); i++) {
      if (children.item(i) instanceof Element && tag.equals(((Element) children.item(i)).getTagName())) {
        out.add((Element) children.item(i));
      }
    }
    return out;
  }
}
