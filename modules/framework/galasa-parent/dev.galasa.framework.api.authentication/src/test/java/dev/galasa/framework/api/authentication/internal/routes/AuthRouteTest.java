/*
 * Copyright contributors to the Galasa project
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package dev.galasa.framework.api.authentication.internal.routes;

import static org.assertj.core.api.Assertions.*;

import java.net.http.HttpHeaders;
import java.net.http.HttpResponse;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;

import javax.servlet.ServletException;
import javax.servlet.ServletOutputStream;

import org.junit.Test;

import dev.galasa.framework.api.authentication.mocks.MockAuthenticationServlet;
import dev.galasa.framework.api.authentication.mocks.MockOidcProvider;
import dev.galasa.framework.api.common.BaseServletTest;
import dev.galasa.framework.api.common.mocks.MockEnvironment;
import dev.galasa.framework.api.common.mocks.MockHttpResponse;
import dev.galasa.framework.api.common.mocks.MockHttpServletRequest;
import dev.galasa.framework.api.common.mocks.MockHttpServletResponse;
import dev.galasa.framework.mocks.FilledMockRBACService;
import dev.galasa.framework.mocks.MockRBACService;
import dev.galasa.framework.mocks.MockIDynamicStatusStoreService;
import dev.galasa.framework.auth.spi.IDexGrpcClient;
import dev.galasa.framework.auth.spi.mocks.MockDexGrpcClient;
import dev.galasa.framework.api.common.mocks.MockFramework;

public class AuthRouteTest extends BaseServletTest {

    @Test
    public void testAuthGetRequestWithClientIdAndCallbackUrlRedirectsToConnector() throws Exception {
        // Given...
        String redirectLocation = "http://my.connector/auth";
        String clientIp = "123.456.789.010";
        String clientId = "my-client";
        String clientCallbackUrl = "http://my.app";
        String encodedCallbackUrl = Base64.getUrlEncoder().encodeToString(clientCallbackUrl.getBytes());

        MockOidcProvider mockOidcProvider = new MockOidcProvider(redirectLocation);

        MockIDynamicStatusStoreService mockDss = new MockIDynamicStatusStoreService();
        MockFramework mockFramework = new MockFramework(mockDss);

        MockAuthenticationServlet servlet = new MockAuthenticationServlet(mockOidcProvider);
        servlet.setFramework(mockFramework);

        Map<String, String[]> queryParams = Map.of(
                "client_id", new String[] { clientId }, "base64_callback_url", new String[] { encodedCallbackUrl }
        );

        MockHttpServletRequest mockRequest = new MockHttpServletRequest(queryParams, null);
        mockRequest.setRemoteAddr(clientIp);

        MockHttpServletResponse servletResponse = new MockHttpServletResponse();

        // When...
        servlet.init();
        servlet.doGet(mockRequest, servletResponse);

        // Then...
        assertThat(servletResponse.getStatus()).isEqualTo(302);
        assertThat(servletResponse.getHeader("Location")).isEqualTo(redirectLocation);
        assertThat(mockDss.data).containsValue(clientCallbackUrl);
    }

    @Test
    public void testAuthGetRequestWithEmptyReturnedLocationHeaderReturnsError() throws Exception {
        // Given...
        String clientIp = "123.456.789.010";
        String clientCallbackUrl = "http://my.app";
        String encodedCallbackUrl = Base64.getUrlEncoder().encodeToString(clientCallbackUrl.getBytes());

        // No "Location" returned from the issuer, will not be able to redirect anywhere to authenticate
        Map<String, List<String>> headers = new HashMap<>();
        BiPredicate<String, String> defaultFilter = (a, b) -> true;
        HttpResponse<String> mockResponse = new MockHttpResponse<String>("", HttpHeaders.of(headers, defaultFilter));

        MockOidcProvider mockOidcProvider = new MockOidcProvider(mockResponse);

        MockAuthenticationServlet servlet = new MockAuthenticationServlet(mockOidcProvider);

        Map<String, String[]> queryParams = Map.of(
                "client_id", new String[] { "my-client" }, "base64_callback_url", new String[] { encodedCallbackUrl }
        );

        MockHttpServletRequest mockRequest = new MockHttpServletRequest(queryParams, null);
        mockRequest.setRemoteAddr(clientIp);

        MockHttpServletResponse servletResponse = new MockHttpServletResponse();
        ServletOutputStream outStream = servletResponse.getOutputStream();

        // When...
        servlet.init();
        servlet.doGet(mockRequest, servletResponse);

        // Then...
        // Expecting this json:
        // {
        //   "error_code": 5054,
        //   "error_message": "GAL5054E: ..."
        // }
        assertThat(servletResponse.getStatus()).isEqualTo(500);
        checkErrorStructure(outStream.toString(), 5054, "GAL5054E", "Internal server error", "The REST API server could not get the URL of the authentication provider (e.g. GitHub/LDAP) from the Galasa Dex component");
    }

    @Test
    public void testAuthGetRequestWithMissingClientIdReturnsBadRequest() throws Exception {
        // Given...
        MockAuthenticationServlet servlet = new MockAuthenticationServlet();

        Map<String, String[]> queryParams = Map.of("base64_callback_url", new String[] { Base64.getUrlEncoder().encodeToString("http://my.callback.url".getBytes()) });
        MockHttpServletRequest mockRequest = new MockHttpServletRequest(queryParams, null);
        MockHttpServletResponse servletResponse = new MockHttpServletResponse();
        ServletOutputStream outStream = servletResponse.getOutputStream();

        // When...
        servlet.init();
        servlet.doGet(mockRequest, servletResponse);

        // Then...
        // Expecting this json:
        // {
        // "error_code" : 5400,
        // "error_message" : "GAL5400E: Error occurred when trying to execute request
        // "/auth". Check your request parameters or report the problem to your Galasa Ecosystem owner."
        // }
        assertThat(servletResponse.getStatus()).isEqualTo(400);
        checkErrorStructure(outStream.toString(), 5400, "GAL5400E", "Error occurred when trying to execute request");
    }

    @Test
    public void testAuthGetRequestWithMissingCallbackUrlReturnsBadRequest() throws Exception {
        // Given...
        MockAuthenticationServlet servlet = new MockAuthenticationServlet();

        Map<String, String[]> queryParams = Map.of("client_id", new String[] { "my-client-id" });
        MockHttpServletRequest mockRequest = new MockHttpServletRequest(queryParams, null);
        MockHttpServletResponse servletResponse = new MockHttpServletResponse();
        ServletOutputStream outStream = servletResponse.getOutputStream();

        // When...
        servlet.init();
        servlet.doGet(mockRequest, servletResponse);

        // Then...
        // Expecting this json:
        // {
        // "error_code" : 5400,
        // "error_message" : "GAL5400E: Error occurred when trying to execute request
        // "/auth". Check your request parameters or report the problem to your Galasa Ecosystem owner."
        // }
        assertThat(servletResponse.getStatus()).isEqualTo(400);
        checkErrorStructure(outStream.toString(), 5400, "GAL5400E", "Error occurred when trying to execute request");
    }

    @Test
    public void testAuthGetRequestWithMissingParamsReturnsBadRequest() throws Exception {
        // Given...
        MockAuthenticationServlet servlet = new MockAuthenticationServlet();

        Map<String, String[]> queryParams = new HashMap<>();
        MockHttpServletRequest mockRequest = new MockHttpServletRequest(queryParams, null);
        MockHttpServletResponse servletResponse = new MockHttpServletResponse();
        ServletOutputStream outStream = servletResponse.getOutputStream();

        // When...
        servlet.init();
        servlet.doGet(mockRequest, servletResponse);

        // Then...
        // Expecting this json:
        // {
        // "error_code" : 5400,
        // "error_message" : "GAL5400E: Error occurred when trying to execute request
        // "/auth". Check your request parameters or report the problem to your Galasa Ecosystem owner."
        // }
        assertThat(servletResponse.getStatus()).isEqualTo(400);
        checkErrorStructure(outStream.toString(), 5400, "GAL5400E", "Error occurred when trying to execute request");
    }

    @Test
    public void testAuthGetRequestWithBadCallbackUrlReturnsBadRequest() throws Exception {
        // Given...
        MockAuthenticationServlet servlet = new MockAuthenticationServlet();

        Map<String, String[]> queryParams = Map.of(
            "client_id", new String[] { "my-client-id" },
            "base64_callback_url", new String[] { Base64.getUrlEncoder().encodeToString("!!!not-a-valid-url?!".getBytes()) }
        );
        MockHttpServletRequest mockRequest = new MockHttpServletRequest(queryParams, null);
        MockHttpServletResponse servletResponse = new MockHttpServletResponse();
        ServletOutputStream outStream = servletResponse.getOutputStream();

        // When...
        servlet.init();
        servlet.doGet(mockRequest, servletResponse);

        // Then...
        // Expecting this json:
        // {
        // "error_code" : 5400,
        // "error_message" : "GAL5400E: Error occurred when trying to execute request
        // "/auth". Check your request parameters or report the problem to your Galasa Ecosystem owner."
        // }
        assertThat(servletResponse.getStatus()).isEqualTo(400);
        checkErrorStructure(outStream.toString(), 5400, "GAL5400E", "Error occurred when trying to execute request");
    }

    @Test
    public void testAuthServletInitWithMissingRequiredEnvVarsThrowsServletException() throws Exception {
        // Given...
        MockOidcProvider mockOidcProvider = new MockOidcProvider();

        IDexGrpcClient mockDexGrpcClient = new MockDexGrpcClient("http://issuer");
        MockEnvironment mockEnv = new MockEnvironment();

        MockRBACService mockRBACService = FilledMockRBACService.createTestRBACService();
        MockFramework mockFramework = new MockFramework(mockRBACService);
        MockAuthenticationServlet servlet = new MockAuthenticationServlet(mockEnv, mockOidcProvider, mockDexGrpcClient, mockFramework, mockRBACService);

        // When...
        Throwable thrown = catchThrowable(() -> {
            servlet.init();
        });

        // Then...
        assertThat(thrown).isInstanceOf(ServletException.class);
    }
}