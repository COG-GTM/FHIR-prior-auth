package org.hl7.davinci.priorauth.authorization;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.servlet.http.HttpServletRequest;

import org.hl7.davinci.priorauth.App;
import org.hl7.davinci.priorauth.PALogger;
import org.hl7.davinci.priorauth.Database.Table;
import org.hl7.fhir.r4.model.ContactPoint;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.Organization;

public class AuthUtils {

    static final Logger logger = PALogger.getLogger();

    public static final int TOKEN_LIFE_MIN = 5;
    private static final String ADMIN_TOKEN = "Y3YWq2l08kvFqy50fQJY";
    private static final String ADMIN_CLIENT_ID = "Admin";
    public static final String ORGANIZATION_ADMIN_TOKEN = "ORGANIZATION_ADMIN_TOKEN";
    private static final String BYPASS_AUTH = "BYPASS_AUTH";

    /**
     * Populate the Client table with default data
     */
    public static void populateClientTable() {
        // Auto register DTR RI
        String clientId = "797da153-9a36-4493-9910-10648a4deb03";
        Organization organization = new Organization();
        organization.setId(clientId);
        organization.setName("MITRE");
        ContactPoint telecom = new ContactPoint();
        telecom.setValue("blangley@example.com");
        organization.setTelecom(Collections.singletonList(telecom));

        HashMap<String, Object> dataMap = new HashMap<>();
        dataMap.put("id", clientId);
        dataMap.put("jwks", "{\"keys\":[{\"ext\":true,\"kty\":\"RSA\",\"e\":\"AQAB\",\"kid\":\"3ab8b05b64d799e289e10a201786b38c\",\"key_ops\":[\"verify\"],\"alg\":\"RS384\",\"n\":\"52tcPrGJgzyGqjcUiHsbSk_PxQ7Uovz4saGxva3iyBoidsekonigJJ3LnFlHYb3vBa2NA-0GpX2E1KhNNcYWAWQFcu069zi0YZ_wWGn6PWZURuonUoKH4dGHggym3xxVUxuA8OPubGe5ji56eic4RPINg0z-TtPlS-H9dnDIVznRUTXf3fy2dqWMuTY4D2e4fXGII6OpFAsEyrOqIoR8pLWGu7AiQkothunopp9q_Gu2xqB6l8BNulsbiwsQMeRE-9SGfeFpyblHiizHDwSqeZ3iv49Ellk4yjmrf6wOaFA2IXRqL1cCLj86B6KIDrjdzOL4lOSiES-PclNpioG2rQ\"}]}");
        dataMap.put("jwks_url", null);
        dataMap.put("token", "Y3YWq2l08kvFqy50fQJY");
        dataMap.put("organization", organization);
        App.getDB().write(Table.CLIENT, dataMap);

        // Auto register Aegis Touchstone
        clientId = "d9dc3d3e-5be5-4882-832b-e74a93c2d01b";
        organization = new Organization();
        organization.setId(clientId);
        organization.setName("Aegis Touchstone");
        telecom = new ContactPoint();
        telecom.setValue("blangley@example.com");
        organization.setTelecom(Collections.singletonList(telecom));

        dataMap = new HashMap<>();
        dataMap.put("id", clientId);
        dataMap.put("jwks", null);
        dataMap.put("jwks_url", "https://touchstone.aegis.net/touchstone/tsJwks?type=RS384");
        dataMap.put("token", "Y3YWq2l08kvFqy50fQJY");
        dataMap.put("organization", organization);
        App.getDB().write(Table.CLIENT, dataMap);
    }

    /**
     * Determine whether or not the access token in the Authorization header is authorized
     * 
     * @param request HttpServletRequest
     * @return true if the access token is valid, false if invalid or no bearer token provided
     */
    public static boolean validateAccessToken(HttpServletRequest request) {

        String bypassAuthEnv = System.getenv(BYPASS_AUTH);
        boolean bypassAuth = bypassAuthEnv != null && bypassAuthEnv.equalsIgnoreCase("true");

        if (bypassAuth) {
            logger.fine("AuthEndpoint::validateAccessToken:Bypass auth enabled");
            return true;
        }

        String accessToken = getAccessToken(request);
        if (accessToken == null) return false;

        if (accessToken.equals(ADMIN_TOKEN)) {
            logger.fine("AuthEndpoint::validateAccessToken:Admin token used");
            return true;
        }

        String timestamp = App.getDB().readString(Table.CLIENT, Collections.singletonMap("token", accessToken), "timestamp");
        if (timestamp == null) return false;

        // Validate token age
        SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        Date issuedAt;
		try {
			issuedAt = formatter.parse(timestamp);
		} catch (java.text.ParseException e) {
            e.printStackTrace();
            logger.log(Level.SEVERE, "AuthEndpoint::validateAccessToken:Error parsing date", e);
            return false;
        }
        
        Date now = new Date();
        long tokenAgeMs = now.getTime() - issuedAt.getTime();

        if (tokenAgeMs > TOKEN_LIFE_MIN * 60000) {
            logger.severe("AuthEndpoint::validateAccessToken:Access Token expired. Max Age " + TOKEN_LIFE_MIN*60000 + " but token age is " + tokenAgeMs);
            return false;
        }

        return true;
    }

    /**
     * Determine whether the client that owns the request's access token may act
     * for the organization with the given identifier. The identifier must be one
     * of the organization identifiers bound to the client at registration.
     *
     * @param request              HttpServletRequest with a validated access token
     * @param organizationIdentifier identifier in the form system|value
     * @return true if the client is registered for the organization
     */
    public static boolean isClientAuthorizedForOrganization(HttpServletRequest request, String organizationIdentifier) {
        if (isBypassAuth()) return true;

        String accessToken = getAccessToken(request);
        if (accessToken == null) return false;
        if (accessToken.equals(ADMIN_TOKEN)) return true;

        String organizationJson = App.getDB().readString(Table.CLIENT, Collections.singletonMap("token", accessToken), "organization");
        return organizationHasIdentifier(organizationJson, organizationIdentifier);
    }

    /**
     * Determine whether the client that created a subscription may still receive
     * notifications for the organization with the given identifier.
     *
     * @param clientId               id recorded on the subscription (from getClientId)
     * @param organizationIdentifier identifier in the form system|value
     * @return true if the client is registered for the organization
     */
    public static boolean isRegisteredClientAuthorizedForOrganization(String clientId, String organizationIdentifier) {
        if (isBypassAuth()) return true;
        if (clientId == null) return false;
        if (clientId.equals(ADMIN_CLIENT_ID)) return true;

        String organizationJson = App.getDB().readString(Table.CLIENT, Collections.singletonMap("id", clientId), "organization");
        return organizationHasIdentifier(organizationJson, organizationIdentifier);
    }

    /**
     * Determine whether the request is authenticated as the operator allowed to
     * bind organization identifiers to clients. The operator token is read from
     * the ORGANIZATION_ADMIN_TOKEN environment variable (or system property);
     * when it is unset no request is an organization admin.
     *
     * @param request HttpServletRequest
     * @return true if the bearer token matches the configured operator token
     */
    public static boolean isOrganizationAdmin(HttpServletRequest request) {
        String expected = System.getenv(ORGANIZATION_ADMIN_TOKEN);
        if (expected == null || expected.isEmpty()) expected = System.getProperty(ORGANIZATION_ADMIN_TOKEN);
        if (expected == null || expected.isEmpty()) return false;

        String accessToken = getAccessToken(request);
        if (accessToken == null) return false;
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                accessToken.getBytes(StandardCharsets.UTF_8));
    }

    private static boolean isBypassAuth() {
        String bypassAuthEnv = System.getenv(BYPASS_AUTH);
        return bypassAuthEnv != null && bypassAuthEnv.equalsIgnoreCase("true");
    }

    private static boolean organizationHasIdentifier(String organizationJson, String organizationIdentifier) {
        if (organizationJson == null || organizationIdentifier == null || organizationIdentifier.isEmpty()) return false;

        Organization organization;
        try {
            organization = (Organization) App.getFhirContext().newJsonParser().parseResource(organizationJson);
        } catch (Exception e) {
            logger.log(Level.SEVERE, "AuthUtils::organizationHasIdentifier:Unable to parse client organization", e);
            return false;
        }

        for (Identifier identifier : organization.getIdentifier()) {
            if (organizationIdentifier.equals(identifier.getSystem() + "|" + identifier.getValue())) return true;
        }
        return false;
    }

    /**
     * Helper method to get client id via the access token from the request
     * 
     * @param request HttpServletRequest
     * @return clientId if it exists or a string explaining why it does not
     */
    public static String getClientId(HttpServletRequest request) {
        String accessToken = getAccessToken(request);
        if (accessToken == null) return "Unknown Client: No Access Token";

        if (accessToken.equals(ADMIN_TOKEN)) return ADMIN_CLIENT_ID;

        String clientId = App.getDB().readString(Table.CLIENT, Collections.singletonMap("token", accessToken), "id");
        return clientId == null ? "Unknown Client: Invalid Access Token" : clientId;
    }

    /**
     * Helper method to get a list of all the supported scopes
     * 
     * @return list of scopes supported
     */
    public static List<String> getSupportedScopes() {
        ArrayList<String> scopes = new ArrayList<>();
        scopes.add("system/*.read");
        scopes.add("offline_access");
        return scopes;
    }

    /**
     * Helper method to read the access token from the Authorization: Bearer {token} header
     * 
     * @param request request to get the token from
     * @return access token if it was included, otherwise null
     */
    private static String getAccessToken(HttpServletRequest request) {
        String authHeader = request.getHeader("Authorization");
        logger.log(Level.FINE, "AuthEndpoint::getAccessToken:Authorization header: " + authHeader);
        if (authHeader != null) {
            String regex = "Bearer (.*)";
            Pattern pattern = Pattern.compile(regex);
            Matcher accessTokenMatcher = pattern.matcher(authHeader);
            if (accessTokenMatcher.find() && accessTokenMatcher.groupCount() == 1) {
                return accessTokenMatcher.group(1);
            }
        }

        return null;
    }
}
