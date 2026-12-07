package org.hl7.davinci.priorauth;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

import org.hl7.fhir.r4.model.codesystems.IssueSeverity;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.Organization;
import org.hl7.fhir.r4.model.OperationOutcome;
import org.hl7.fhir.r4.model.Subscription;
import org.hl7.fhir.r4.model.OperationOutcome.OperationOutcomeIssueComponent;
import org.hl7.fhir.r4.model.Subscription.SubscriptionStatus;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.web.server.LocalServerPort;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import org.hl7.davinci.priorauth.Database.Table;
import org.hl7.davinci.priorauth.authorization.AuthUtils;

import ca.uhn.fhir.validation.ValidationResult;

@RunWith(SpringRunner.class)
@TestPropertySource(properties = "server.servlet.contextPath=/fhir")
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
public class SubscriptionEndpointTest {

    @LocalServerPort
    private int port;

    @Autowired
    private WebApplicationContext wac;

    private static ResultMatcher cors = MockMvcResultMatchers.header().string("Access-Control-Allow-Origin", "*");
    private static ResultMatcher ok = MockMvcResultMatchers.status().isOk();
    private static ResultMatcher badRequest = MockMvcResultMatchers.status().isBadRequest();
    private static ResultMatcher created = MockMvcResultMatchers.status().isCreated();
    private static ResultMatcher unauthorized = MockMvcResultMatchers.status().isUnauthorized();
    private static ResultMatcher forbidden = MockMvcResultMatchers.status().isForbidden();

    private static final String CLIENT_ID = "subscription-test-client";
    private static final String CLIENT_TOKEN = "subscription-test-token";
    private static final String CLIENT_ORG = "http://hl7.org/fhir/sid/us-npi|1111111111";
    private static final String OTHER_ORG = "http://hl7.org/fhir/sid/us-npi|2222222222";

    private static String claim;
    private static String subscriptionEmail;
    private static String subscriptionPended;
    private static String subscriptionGranted;
    private static String subscriptionOrg;

    @BeforeClass
    public static void setup() throws IOException {
        App.initializeAppDB();

        Path modulesFolder = Paths.get("src/test/resources");
        Path fixture = modulesFolder.resolve("subscription-resthook.json");
        subscriptionPended = new String(Files.readAllBytes(fixture));
        fixture = modulesFolder.resolve("subscription-websocket.json");
        subscriptionGranted = new String(Files.readAllBytes(fixture));
        fixture = modulesFolder.resolve("subscription-email.json");
        subscriptionEmail = new String(Files.readAllBytes(fixture));
        fixture = modulesFolder.resolve("subscription-resthook-org.json");
        subscriptionOrg = new String(Files.readAllBytes(fixture));

        // Register a client for CLIENT_ORG with a valid access token
        Organization organization = new Organization();
        organization.setId(CLIENT_ID);
        organization.setName("Subscription Test Clinic");
        String[] orgParts = CLIENT_ORG.split("\\|");
        organization.addIdentifier(new Identifier().setSystem(orgParts[0]).setValue(orgParts[1]));
        Map<String, Object> clientMap = new HashMap<String, Object>();
        clientMap.put("id", CLIENT_ID);
        clientMap.put("jwks_url", "https://93.184.215.14/jwks");
        clientMap.put("token", CLIENT_TOKEN);
        clientMap.put("organization", organization);
        App.getDB().delete(Table.CLIENT, CLIENT_ID);
        App.getDB().write(Table.CLIENT, clientMap);

        // Add Claim to the Database so a ClaimResponse can be added
        fixture = modulesFolder.resolve("claim-minimal.json");
        claim = new String(Files.readAllBytes(fixture));
        Map<String, Object> claimMap = new HashMap<String, Object>();
        claimMap.put("id", "minimal-granted");
        claimMap.put("patient", "pat013");
        claimMap.put("status", "active");
        claimMap.put("resource", claim);
        App.getDB().write(Table.CLAIM, claimMap);

        // Add Claim to the Database so a ClaimResponse can be added
        fixture = modulesFolder.resolve("claim-minimal.json");
        claim = new String(Files.readAllBytes(fixture));
        claimMap = new HashMap<String, Object>();
        claimMap.put("id", "minimal-pended");
        claimMap.put("patient", "pat013");
        claimMap.put("status", "active");
        claimMap.put("resource", claim);
        App.getDB().write(Table.CLAIM, claimMap);

        // Add a granted ClaimResponse to the Database so a Subscription can be added
        fixture = modulesFolder.resolve("claimresponse-pended.json");
        String claimResponse = new String(Files.readAllBytes(fixture));
        Map<String, Object> claimResponseMap = new HashMap<String, Object>();
        claimResponseMap.put("id", "granted");
        claimResponseMap.put("claimId", "minimal-granted");
        claimResponseMap.put("patient", "pat013");
        claimResponseMap.put("status", "active");
        claimResponseMap.put("outcome", "A1");
        claimResponseMap.put("resource", claimResponse);
        App.getDB().write(Table.CLAIM_RESPONSE, claimResponseMap);

        // Add a pended ClaimResponse to the Database so a Subscription can be added
        fixture = modulesFolder.resolve("claimresponse-pended.json");
        claimResponse = new String(Files.readAllBytes(fixture));
        claimResponseMap = new HashMap<String, Object>();
        claimResponseMap.put("id", "pended");
        claimResponseMap.put("claimId", "minimal-pended");
        claimResponseMap.put("patient", "pat013");
        claimResponseMap.put("status", "active");
        claimResponseMap.put("outcome", "A4");
        claimResponseMap.put("resource", claimResponse);
        App.getDB().write(Table.CLAIM_RESPONSE, claimResponseMap);

        // Add a resthook subscription to the Database
        Map<String, Object> subscriptionMap = new HashMap<String, Object>();
        subscriptionMap.put("id", "minimal");
        subscriptionMap.put("claimResponseId", "pended");
        subscriptionMap.put("patient", "pat013");
        subscriptionMap.put("status", "active");
        subscriptionMap.put("resource", subscriptionPended);
        App.getDB().write(Table.SUBSCRIPTION, subscriptionMap);
    }

    @AfterClass
    public static void cleanup() {
        App.getDB().delete(Table.CLAIM);
        App.getDB().delete(Table.CLAIM_RESPONSE);
        App.getDB().delete(Table.SUBSCRIPTION);
        App.getDB().delete(Table.CLIENT, CLIENT_ID);
    }

    private MockHttpServletRequestBuilder postSubscription(String body, String token) {
        MockHttpServletRequestBuilder requestBuilder = MockMvcRequestBuilders.post("/Subscription").content(body)
                .header("Content-Type", "application/fhir+json").header("Access-Control-Request-Method", "POST")
                .header("Origin", "http://localhost:" + port);
        if (token != null)
            requestBuilder.header("Authorization", "Bearer " + token);
        return requestBuilder;
    }

    private static final String REGISTRATION = "{\"jwks_url\": \"https://93.184.215.14/jwks\", "
            + "\"organization_name\": \"Registration Test\", \"organization_contact\": \"test@example.org\", "
            + "\"organization_identifier\": \"" + CLIENT_ORG + "\"}";

    private MockHttpServletRequestBuilder postRegistration(String body, String token) {
        MockHttpServletRequestBuilder requestBuilder = MockMvcRequestBuilders.post("/auth/register").content(body)
                .header("Content-Type", "application/json");
        if (token != null)
            requestBuilder.header("Authorization", "Bearer " + token);
        return requestBuilder;
    }

    @Test
    public void registrationWithOrganizationIdentifierRequiresOperatorToken() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(wac).build();
        mockMvc.perform(postRegistration(REGISTRATION, null)).andExpect(forbidden);
        mockMvc.perform(postRegistration(REGISTRATION, CLIENT_TOKEN)).andExpect(forbidden);

        String environmentAdminToken = System.getenv(AuthUtils.ORGANIZATION_ADMIN_TOKEN);
        String adminToken = environmentAdminToken == null || environmentAdminToken.isEmpty()
                ? "test-organization-admin" : environmentAdminToken;
        System.setProperty(AuthUtils.ORGANIZATION_ADMIN_TOKEN, adminToken);
        try {
            mockMvc.perform(postRegistration(REGISTRATION, "wrong-admin-token")).andExpect(forbidden);
            mockMvc.perform(postRegistration(REGISTRATION.replace("https://93.184.215.14/jwks", "http://93.184.215.14/jwks"),
                    adminToken)).andExpect(badRequest);
            MvcResult mvcresult = mockMvc.perform(postRegistration(REGISTRATION, adminToken))
                    .andExpect(ok).andReturn();
            java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("client_id: \"([^\"]+)\"")
                    .matcher(mvcresult.getResponse().getContentAsString());
            Assert.assertTrue(matcher.find());
            String clientId = matcher.group(1);
            try {
                String organizationJson = App.getDB().readString(Table.CLIENT,
                        java.util.Collections.singletonMap("id", clientId), "organization");
                Organization organization = (Organization) App.getFhirContext().newJsonParser()
                        .parseResource(organizationJson);
                Assert.assertEquals(1, organization.getIdentifier().size());
                Identifier identifier = organization.getIdentifier().get(0);
                Assert.assertEquals(CLIENT_ORG, identifier.getSystem() + "|" + identifier.getValue());
                Assert.assertTrue(AuthUtils.isRegisteredClientAuthorizedForOrganization(clientId, CLIENT_ORG));
            } finally {
                App.getDB().delete(Table.CLIENT, clientId);
            }
        } finally {
            System.clearProperty(AuthUtils.ORGANIZATION_ADMIN_TOKEN);
        }
    }

    @Test
    public void registrationWithoutOrganizationIdentifierIsOpen() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(wac).build();
        String body = "{\"jwks_url\": \"https://93.184.215.14/jwks\", \"organization_name\": \"Open Test\", "
                + "\"organization_contact\": \"test@example.org\"}";
        MvcResult mvcresult = mockMvc.perform(postRegistration(body, null)).andExpect(ok).andReturn();
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("client_id: \"([^\"]+)\"")
                .matcher(mvcresult.getResponse().getContentAsString());
        Assert.assertTrue(matcher.find());
        App.getDB().delete(Table.CLIENT, matcher.group(1));
    }

    private void assertOperationOutcome(MvcResult mvcresult) throws Exception {
        String responseBody = mvcresult.getResponse().getContentAsString();
        OperationOutcome outcome = (OperationOutcome) App.getFhirContext().newJsonParser().parseResource(responseBody);
        Assert.assertFalse(outcome.getIssue().isEmpty());
    }

    private int countSubscriptionsFor(String orgId) {
        return App.getDB().readAll(Table.SUBSCRIPTION, java.util.Collections.singletonMap("orgId", orgId)).size();
    }

    @Test
    public void anonymousSubscriptionIsUnauthorized() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(wac).build();
        int before = countSubscriptionsFor(CLIENT_ORG);
        MvcResult mvcresult = mockMvc.perform(postSubscription(subscriptionOrg, null)).andExpect(unauthorized)
                .andExpect(cors).andReturn();
        assertOperationOutcome(mvcresult);

        mockMvc.perform(postSubscription(subscriptionOrg, "not-a-real-token")).andExpect(unauthorized);
        Assert.assertEquals(before, countSubscriptionsFor(CLIENT_ORG));
    }

    @Test
    public void subscriptionForOwnOrganizationIsCreated() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(wac).build();
        int before = countSubscriptionsFor(CLIENT_ORG);
        MvcResult mvcresult = mockMvc.perform(postSubscription(subscriptionOrg, CLIENT_TOKEN)).andExpect(created)
                .andExpect(cors).andReturn();
        Subscription subscription = (Subscription) App.getFhirContext().newJsonParser()
                .parseResource(mvcresult.getResponse().getContentAsString());
        Assert.assertEquals(SubscriptionStatus.ACTIVE, subscription.getStatus());
        Assert.assertEquals(before + 1, countSubscriptionsFor(CLIENT_ORG));
    }

    @Test
    public void subscriptionRecordsCreatingClient() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(wac).build();
        MvcResult mvcresult = mockMvc.perform(postSubscription(subscriptionOrg, CLIENT_TOKEN)).andExpect(created)
                .andReturn();
        Subscription subscription = (Subscription) App.getFhirContext().newJsonParser()
                .parseResource(mvcresult.getResponse().getContentAsString());
        String clientId = App.getDB().readString(Table.SUBSCRIPTION,
                java.util.Collections.singletonMap("id", FhirUtils.getIdFromResource(subscription)), "clientId");
        Assert.assertEquals(CLIENT_ID, clientId);
    }

    @Test
    public void notificationsRequireARegisteredSubscriber() {
        Assert.assertTrue(AuthUtils.isRegisteredClientAuthorizedForOrganization(CLIENT_ID, CLIENT_ORG));
        Assert.assertFalse(AuthUtils.isRegisteredClientAuthorizedForOrganization(CLIENT_ID, OTHER_ORG));
        Assert.assertFalse(AuthUtils.isRegisteredClientAuthorizedForOrganization(null, CLIENT_ORG));
        Assert.assertFalse(AuthUtils.isRegisteredClientAuthorizedForOrganization("unknown-client", CLIENT_ORG));
    }

    @Test
    public void subscriptionForAnotherOrganizationIsForbidden() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(wac).build();
        String body = subscriptionOrg.replace(CLIENT_ORG, OTHER_ORG);
        MvcResult mvcresult = mockMvc.perform(postSubscription(body, CLIENT_TOKEN)).andExpect(forbidden)
                .andExpect(cors).andReturn();
        assertOperationOutcome(mvcresult);
        Assert.assertEquals(0, countSubscriptionsFor(OTHER_ORG));
    }

    @Test
    public void subscriptionWithInternalOrInsecureEndpointIsRejected() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(wac).build();
        String publicEndpoint = "https://93.184.215.14/fhir/SubscriptionNotification";
        String[] badEndpoints = { "http://93.184.215.14/fhir/SubscriptionNotification",
                "https://169.254.169.254/latest/meta-data/", "https://127.0.0.1:9015/fhir/Claim",
                "https://10.42.18.21:9015/fhir", "https://localhost/hook", "https://[::1]/hook" };
        int before = countSubscriptionsFor(CLIENT_ORG);
        for (String endpoint : badEndpoints) {
            String body = subscriptionOrg.replace(publicEndpoint, endpoint);
            MvcResult mvcresult = mockMvc.perform(postSubscription(body, CLIENT_TOKEN)).andExpect(badRequest)
                    .andExpect(cors).andReturn();
            assertOperationOutcome(mvcresult);
        }
        Assert.assertEquals(before, countSubscriptionsFor(CLIENT_ORG));
    }

    @Test
    public void submitSubscriptionToPendedClaimTest() throws Exception {
        // Test that we can POST /fhir/Subscription
        DefaultMockMvcBuilder builder = MockMvcBuilders.webAppContextSetup(wac);
        MockMvc mockMvc = builder.build();
        MockHttpServletRequestBuilder requestBuilder = MockMvcRequestBuilders.post("/Subscription")
                .content(subscriptionPended).header("Content-Type", "application/fhir+json")
                .header("Authorization", "Bearer " + CLIENT_TOKEN)
                .header("Access-Control-Request-Method", "POST").header("Origin", "http://localhost:" + port);

        // Test the response has CORS headers and returned status 200
        MvcResult mvcresult = mockMvc.perform(requestBuilder).andExpect(ok).andExpect(cors).andReturn();

        // Test the response is a JSON Subscription
        String responseBody = mvcresult.getResponse().getContentAsString();
        Subscription subscriptionResponse = (Subscription) App.getFhirContext().newJsonParser()
                .parseResource(responseBody);
        Assert.assertNotNull(subscriptionResponse);

        // Test the Subscription has an ID and the status is active
        Assert.assertNotNull(FhirUtils.getIdFromResource(subscriptionResponse));
        Assert.assertEquals(SubscriptionStatus.ACTIVE, subscriptionResponse.getStatus());

        // Test that the database contains the proper entries
        Map<String, Object> constraintMap = new HashMap<String, Object>();
        constraintMap.put("claimResponseId", "pended");
        constraintMap.put("patient", "pat013");
        Assert.assertNotNull(App.getDB().read(Table.SUBSCRIPTION, constraintMap));

        // Validate the response
        ValidationResult result = ValidationHelper.validate(subscriptionResponse);
        Assert.assertTrue(result.isSuccessful());
    }

    @Test
    public void submitSubscriptionToGrantedClaimTest() throws Exception {
        // Test that we can POST /fhir/Subscription
        DefaultMockMvcBuilder builder = MockMvcBuilders.webAppContextSetup(wac);
        MockMvc mockMvc = builder.build();
        MockHttpServletRequestBuilder requestBuilder = MockMvcRequestBuilders.post("/Subscription")
                .content(subscriptionGranted).header("Content-Type", "application/fhir+json")
                .header("Authorization", "Bearer " + CLIENT_TOKEN)
                .header("Access-Control-Request-Method", "POST").header("Origin", "http://localhost:" + port);

        // Test the response has CORS headers and returned status 400
        MvcResult mvcresult = mockMvc.perform(requestBuilder).andExpect(badRequest).andExpect(cors).andReturn();

        // Test the response is a JSON OperationOutcome
        String responseBody = mvcresult.getResponse().getContentAsString();
        OperationOutcome subscriptionResponse = (OperationOutcome) App.getFhirContext().newJsonParser()
                .parseResource(responseBody);
        Assert.assertNotNull(subscriptionResponse);

        // Validate the response
        ValidationResult result = ValidationHelper.validate(subscriptionResponse);
        Assert.assertTrue(result.isSuccessful());
    }

    @Test
    public void submitWrongResource() throws Exception {
        // Test posting the wrong resource gives an OperationOutcome
        DefaultMockMvcBuilder builder = MockMvcBuilders.webAppContextSetup(wac);
        MockMvc mockMvc = builder.build();
        MockHttpServletRequestBuilder requestBuilder = MockMvcRequestBuilders.post("/Subscription").content(claim)
                .header("Content-Type", "application/fhir+json").header("Authorization", "Bearer " + CLIENT_TOKEN).header("Access-Control-Request-Method", "POST")
                .header("Origin", "http://localhost:" + port);

        // Test the response has CORS headers and returned status 400
        MvcResult mvcresult = mockMvc.perform(requestBuilder).andExpect(badRequest).andExpect(cors).andReturn();

        // Test the response is a JSON OperationOutcome
        String responseBody = mvcresult.getResponse().getContentAsString();
        OperationOutcome subscriptionResponse = (OperationOutcome) App.getFhirContext().newJsonParser()
                .parseResource(responseBody);
        Assert.assertNotNull(subscriptionResponse);

        // Validate the response
        ValidationResult result = ValidationHelper.validate(subscriptionResponse);
        Assert.assertTrue(result.isSuccessful());
    }

    @Test
    public void submitInvalidSubscriptionType() throws Exception {
        // Test a subscription with an invalid channel type fails
        DefaultMockMvcBuilder builder = MockMvcBuilders.webAppContextSetup(wac);
        MockMvc mockMvc = builder.build();
        MockHttpServletRequestBuilder requestBuilder = MockMvcRequestBuilders.post("/Subscription")
                .content(subscriptionEmail).header("Content-Type", "application/fhir+json")
                .header("Authorization", "Bearer " + CLIENT_TOKEN)
                .header("Access-Control-Request-Method", "POST").header("Origin", "http://localhost:" + port);

        // Test the response has CORS headers and returned status 400
        MvcResult mvcresult = mockMvc.perform(requestBuilder).andExpect(badRequest).andExpect(cors).andReturn();

        // Test the response is a JSON OperationOutcome
        String responseBody = mvcresult.getResponse().getContentAsString();
        OperationOutcome subscriptionResponse = (OperationOutcome) App.getFhirContext().newJsonParser()
                .parseResource(responseBody);
        Assert.assertNotNull(subscriptionResponse);

        // Validate the response
        ValidationResult result = ValidationHelper.validate(subscriptionResponse);
        Assert.assertTrue(result.isSuccessful());
    }

    @Test
    public void deleteSubscription() throws Exception {
        // Test we can DELETE /fhir/Subscription
        DefaultMockMvcBuilder builder = MockMvcBuilders.webAppContextSetup(wac);
        MockMvc mockMvc = builder.build();
        MockHttpServletRequestBuilder requestBuilder = MockMvcRequestBuilders.delete("/Subscription")
                .param("identifier", "minimal").param("patient.identifier", "pat013")
                .header("Content-Type", "application/fhir+json").header("Access-Control-Request-Method", "DELETE")
                .header("Origin", "http://localhost:" + port);

        // Test the response has CORS headers and returned status 200
        MvcResult mvcresult = mockMvc.perform(requestBuilder).andExpect(ok).andExpect(cors).andReturn();

        // Test the response is a JSON OperationOutcome
        String responseBody = mvcresult.getResponse().getContentAsString();
        OperationOutcome subscriptionResponse = (OperationOutcome) App.getFhirContext().newJsonParser()
                .parseResource(responseBody);
        Assert.assertNotNull(subscriptionResponse);

        // Validate there no errors in the outcome
        for (OperationOutcomeIssueComponent issue : subscriptionResponse.getIssue()) {
            Assert.assertNotEquals(issue.getSeverity(), IssueSeverity.FATAL);
            Assert.assertNotEquals(issue.getSeverity(), IssueSeverity.ERROR);
        }

        // Validate the response
        ValidationResult result = ValidationHelper.validate(subscriptionResponse);
        Assert.assertTrue(result.isSuccessful());
    }

    @Test
    public void searchSubscriptions() throws Exception {
        // Test that we can GET /fhir/Subscription.
        DefaultMockMvcBuilder builder = MockMvcBuilders.webAppContextSetup(wac);
        MockMvc mockMvc = builder.build();
        MockHttpServletRequestBuilder requestBuilder = MockMvcRequestBuilders
                .get("/Subscription?patient.identifier=pat013").header("Accept", "application/fhir+json")
                .header("Access-Control-Request-Method", "GET").header("Origin", "http://localhost:" + port);

        // Test the response has CORS headers and returned status 200
        MvcResult mvcresult = mockMvc.perform(requestBuilder).andExpect(ok).andExpect(cors).andReturn();

        // Test the response is a JSON Bundle
        String body = mvcresult.getResponse().getContentAsString();
        Bundle bundle = (Bundle) App.getFhirContext().newJsonParser().parseResource(body);
        Assert.assertNotNull(bundle);

        // Validate the response.
        ValidationResult result = ValidationHelper.validate(bundle);
        Assert.assertTrue(result.isSuccessful());
    }

    @Test
    public void searchSubscriptionsXml() throws Exception {
        // Test that we can GET /fhir/Subscription.
        DefaultMockMvcBuilder builder = MockMvcBuilders.webAppContextSetup(wac);
        MockMvc mockMvc = builder.build();
        MockHttpServletRequestBuilder requestBuilder = MockMvcRequestBuilders
                .get("/Subscription?patient.identifier=pat013").header("Accept", "application/fhir+xml")
                .header("Access-Control-Request-Method", "GET").header("Origin", "http://localhost:" + port);

        // Test the response has CORS headers and returned status 200
        MvcResult mvcresult = mockMvc.perform(requestBuilder).andExpect(ok).andExpect(cors).andReturn();

        // Test the response is a XML Bundle
        String body = mvcresult.getResponse().getContentAsString();
        Bundle bundle = (Bundle) App.getFhirContext().newXmlParser().parseResource(body);
        Assert.assertNotNull(bundle);

        // Validate the response.
        ValidationResult result = ValidationHelper.validate(bundle);
        Assert.assertTrue(result.isSuccessful());
    }

    @Test
    public void subscriptionExists() {
        Map<String, Object> constraintMap = new HashMap<String, Object>();
        constraintMap.put("id", "minimal");
        constraintMap.put("patient", "pat013");
        Subscription subscription = (Subscription) App.getDB().read(Table.SUBSCRIPTION, constraintMap);
        Assert.assertNotNull(subscription);
    }

    @Test
    public void getSubscription() throws Exception {
        // Test that we can get fhir/Subscription/minimal
        DefaultMockMvcBuilder builder = MockMvcBuilders.webAppContextSetup(wac);
        MockMvc mockMvc = builder.build();
        MockHttpServletRequestBuilder requestBuilder = MockMvcRequestBuilders
                .get("/Subscription?identifier=pended&patient.identifier=pat013")
                .header("Accept", "application/fhir+json").header("Access-Control-Request-Method", "GET")
                .header("Origin", "http://localhost:" + port);

        // Test the response has CORS headers and returned status 200
        MvcResult mvcresult = mockMvc.perform(requestBuilder).andExpect(ok).andExpect(cors).andReturn();

        // Test the response is a JSON Bundle
        String body = mvcresult.getResponse().getContentAsString();
        Bundle bundle = (Bundle) App.getFhirContext().newJsonParser().parseResource(body);
        Assert.assertNotNull(bundle);

        // Validate the response.
        ValidationResult result = ValidationHelper.validate(bundle);
        Assert.assertTrue(result.isSuccessful());
    }

    @Test
    public void getSubscriptionXml() throws Exception {
        // Test that we can get fhir/Subscription/minimal
        DefaultMockMvcBuilder builder = MockMvcBuilders.webAppContextSetup(wac);
        MockMvc mockMvc = builder.build();
        MockHttpServletRequestBuilder requestBuilder = MockMvcRequestBuilders
                .get("/Subscription?identifier=pended&patient.identifier=pat013")
                .header("Accept", "application/fhir+xml").header("Access-Control-Request-Method", "GET")
                .header("Origin", "http://localhost:" + port);

        // Test the response has CORS headers and returned status 200
        MvcResult mvcresult = mockMvc.perform(requestBuilder).andExpect(ok).andExpect(cors).andReturn();

        // Test the response is a XML Bundle
        String body = mvcresult.getResponse().getContentAsString();
        Bundle bundle = (Bundle) App.getFhirContext().newXmlParser().parseResource(body);
        Assert.assertNotNull(bundle);

        // Validate the response.
        ValidationResult result = ValidationHelper.validate(bundle);
        Assert.assertTrue(result.isSuccessful());
    }

    @Test
    public void getSubscriptionThatDoesNotExist() throws Exception {
        // Test that non-existent Subscription returns 200 and an empty bundle
        DefaultMockMvcBuilder builder = MockMvcBuilders.webAppContextSetup(wac);
        MockMvc mockMvc = builder.build();
        MockHttpServletRequestBuilder requestBuilder = MockMvcRequestBuilders
                .get("/Subscription?identifier=ClaimResponseThatDoesNotExist&patient.identifier=45")
                .header("Accept", "application/fhir+json").header("Access-Control-Request-Method", "GET")
                .header("Origin", "http://localhost:" + port);

        // Test the response has CORS headers and returned status 200
        MvcResult mvcresult = mockMvc.perform(requestBuilder).andExpect(ok).andExpect(cors).andReturn();

        // Test the response is a JSON Bundle
        String body = mvcresult.getResponse().getContentAsString();
        Bundle bundle = (Bundle) App.getFhirContext().newJsonParser().parseResource(body);
        Assert.assertNotNull(bundle);

        // Validate the bundle is empty
        Assert.assertEquals(0, bundle.getTotal());
    }
}