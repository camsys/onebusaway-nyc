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
package org.onebusaway.nyc.sms.impl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

import org.junit.Test;
import org.mockito.Mockito;
import org.onebusaway.exceptions.ServiceException;

import com.opensymphony.xwork2.ActionInvocation;

/**
 * Checks that {@link SmsExceptionInterceptor} turns unexpected exceptions into the generic error
 * result, leaves {@link ServiceException} to its existing mapping, and passes normal requests through.
 */
public class SmsExceptionInterceptorTest {

  private final SmsExceptionInterceptor interceptor = new SmsExceptionInterceptor();

  @Test
  public void unexpectedExceptionReturnsGenericError() throws Exception {
    ActionInvocation invocation = Mockito.mock(ActionInvocation.class);
    Mockito.when(invocation.invoke()).thenThrow(new IllegalStateException("secret internal detail"));

    String result = interceptor.intercept(invocation);

    assertEquals(SmsExceptionInterceptor.GENERIC_ERROR, result);
    assertEquals(false, result.contains("secret"));
  }

  @Test
  public void serviceExceptionIsRethrownForExistingMapping() throws Exception {
    ServiceException expected = new ServiceException() {
      private static final long serialVersionUID = 1L;
    };
    ActionInvocation invocation = Mockito.mock(ActionInvocation.class);
    Mockito.when(invocation.invoke()).thenThrow(expected);

    try {
      interceptor.intercept(invocation);
      fail("ServiceException should propagate");
    } catch (ServiceException e) {
      assertSame(expected, e);
    }
  }

  @Test
  public void normalRequestPassesThrough() throws Exception {
    ActionInvocation invocation = Mockito.mock(ActionInvocation.class);
    Mockito.when(invocation.invoke()).thenReturn("success");

    assertEquals("success", interceptor.intercept(invocation));
  }
}
