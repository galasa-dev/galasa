/*
 * Copyright contributors to the Galasa project
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package dev.galasa.framework.api.authentication.internal.routes;

import java.io.IOException;
import java.util.Base64;
import java.util.UUID;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.google.common.net.HttpHeaders;

import dev.galasa.framework.api.authentication.IOidcProvider;
import dev.galasa.framework.api.common.HttpRequestContext;
import dev.galasa.framework.api.common.InternalServletException;
import dev.galasa.framework.api.common.QueryParameters;
import dev.galasa.framework.api.common.ResponseBuilder;
import dev.galasa.framework.api.common.ServletError;
import dev.galasa.framework.api.common.SupportedQueryParameterNames;
import dev.galasa.framework.spi.FrameworkException;
import dev.galasa.framework.spi.IDynamicStatusStoreService;

import static dev.galasa.framework.api.common.ServletErrorMessage.*;

public class AuthRoute extends AbstractAuthRoute {

    // Query parameters
    public static final String QUERY_PARAMETER_CLIENT_ID = "client_id";
    public static final String QUERY_PARAMETER_BASE64_CALLBACK_URL = "base64_callback_url";
    public static final SupportedQueryParameterNames SUPPORTED_QUERY_PARAMETER_NAMES = new SupportedQueryParameterNames(
        QUERY_PARAMETER_CLIENT_ID,
        QUERY_PARAMETER_BASE64_CALLBACK_URL
    );

    // Regex to match endpoint /auth and /auth/
    private static final String PATH_PATTERN = "\\/?";

    // Allow auth-related DSS properties to live for 10 minutes before being deleted from the DSS
    private static final long AUTH_DSS_STATE_EXPIRY_SECONDS = 10 * 60;

    private IOidcProvider oidcProvider;
    private IDynamicStatusStoreService dssService;

    public AuthRoute(
        ResponseBuilder responseBuilder,
        IOidcProvider oidcProvider,
        IDynamicStatusStoreService dssService
    ) {
        super(responseBuilder, PATH_PATTERN);
        this.oidcProvider = oidcProvider;
        this.dssService = dssService;
    }

    @Override
    public SupportedQueryParameterNames getSupportedQueryParameterNames() {
        return SUPPORTED_QUERY_PARAMETER_NAMES ;
    }

    /**
     * Sending a GET request to /auth redirects to the OpenID Connect provider's
     * authorization endpoint to authenticate a user.
     */
    @Override
    public HttpServletResponse handleGetRequest(String pathInfo, QueryParameters queryParams,
            HttpRequestContext requestContext, HttpServletResponse response) throws ServletException, IOException, FrameworkException {

        logger.info("AuthRoute: handleGetRequest() entered.");
        HttpServletRequest request = requestContext.getRequest();

        try {
            String clientId = sanitizeString(queryParams.getSingleString(QUERY_PARAMETER_CLIENT_ID, null));
            String encodedClientCallbackUrl = queryParams.getSingleString(QUERY_PARAMETER_BASE64_CALLBACK_URL, null);

            String clientCallbackUrl = null;
            if (encodedClientCallbackUrl != null) {
                clientCallbackUrl = decodeClientCallbackUrl(request, encodedClientCallbackUrl);
            }

            // Make sure the required query parameters exist
            if (clientId == null || clientCallbackUrl == null || !isUrlValid(clientCallbackUrl)) {
                ServletError error = new ServletError(GAL5400_BAD_REQUEST, request.getServletPath());
                throw new InternalServletException(error, HttpServletResponse.SC_BAD_REQUEST);
            }

            String stateId = generateStateId(request.getRemoteAddr());

            // Get the redirect URL to the upstream connector and add it to the response's "Location" header
            String authUrl = oidcProvider.getConnectorRedirectUrl(clientId, AuthCallbackRoute.getExternalAuthCallbackUrl(), stateId);
            if (authUrl != null) {
                logger.info("Redirect URL to upstream connector received: " + authUrl);
                response.addHeader(HttpHeaders.LOCATION, authUrl);

                // Store the callback URL in the DSS to redirect to at the end of the authentication process
                dssService.put(stateId + DSS_CALLBACK_URL_PROPERTY_SUFFIX, clientCallbackUrl, AUTH_DSS_STATE_EXPIRY_SECONDS);

            } else {
                ServletError error = new ServletError(GAL5054_FAILED_TO_GET_CONNECTOR_URL);
                throw new InternalServletException(error, HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
        } catch (InterruptedException e) {
            logger.error("GET request to the OpenID Connect provider's authorization endpoint was interrupted.", e);

            ServletError error = new ServletError(GAL5000_GENERIC_API_ERROR);
            throw new InternalServletException(error, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, e);
        }

        return getResponseBuilder().buildResponse(request, response, null, null, HttpServletResponse.SC_FOUND);
    }

    // Creates a random ID to identify an auth request
    private String generateStateId(String clientIp) {
        String stateId = UUID.randomUUID().toString();
        if (clientIp != null && !clientIp.isBlank()) {
            stateId += "-" + clientIp;
        }
        return stateId;
    }

    private String decodeClientCallbackUrl(HttpServletRequest request, String encodedClientCallbackUrl)
            throws InternalServletException {
        String clientCallbackUrl = null;
        try {
            byte[] decodedUrlBytes = Base64.getUrlDecoder().decode(encodedClientCallbackUrl);
            clientCallbackUrl = sanitizeString(new String(decodedUrlBytes));
        } catch (IllegalArgumentException e) {
            ServletError error = new ServletError(GAL5400_BAD_REQUEST, request.getServletPath());
            throw new InternalServletException(error, HttpServletResponse.SC_BAD_REQUEST);
        }
        return clientCallbackUrl;
    }
}
