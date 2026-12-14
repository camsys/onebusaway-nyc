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

import org.onebusaway.exceptions.ServiceException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.opensymphony.xwork2.ActionInvocation;
import com.opensymphony.xwork2.interceptor.AbstractInterceptor;

/**
 * Top-level safety net for the SMS tier: any unexpected exception is logged server-side and
 * answered with the generic error result, so a stack trace is never written to the response.
 * A {@link ServiceException} is rethrown so it still reaches its existing exception mapping.
 */
public class SmsExceptionInterceptor extends AbstractInterceptor {

  private static final long serialVersionUID = 1L;

  public static final String GENERIC_ERROR = "GenericError";

  private static final Logger _log = LoggerFactory.getLogger(SmsExceptionInterceptor.class);

  @Override
  public String intercept(ActionInvocation invocation) throws Exception {
    try {
      return invocation.invoke();
    } catch (ServiceException e) {
      throw e;
    } catch (Exception e) {
      String actionName = invocation.getProxy() != null ? invocation.getProxy().getActionName() : "unknown";
      _log.error("unexpected exception in SMS action " + actionName, e);
      return GENERIC_ERROR;
    }
  }
}
