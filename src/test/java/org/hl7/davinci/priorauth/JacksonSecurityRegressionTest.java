package org.hl7.davinci.priorauth;

import java.io.InputStream;
import java.util.Collections;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.core.Version;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.PackageVersion;

import org.hl7.davinci.rules.RequestMapping;
import org.hl7.davinci.rules.TopicMetadata;
import org.hl7.fhir.r4.model.Claim.ItemComponent;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.junit.Assert;
import org.junit.Test;

/**
 * Regression tests for CVE-2026-142546 (XRAY-1204890) in com.fasterxml.jackson.core:jackson-databind.
 */
public class JacksonSecurityRegressionTest {

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "@type")
    @JsonSubTypes({
            @JsonSubTypes.Type(value = BranchNode.class, name = "branch"),
            @JsonSubTypes.Type(value = LeafNode.class, name = "leaf")
    })
    public interface PolyNode {
    }

    public static class BranchNode implements PolyNode {
        public List<PolyNode> children;
    }

    public static class LeafNode implements PolyNode {
        public String payload;
    }

    @Test
    public void testJacksonDatabindVersionIsPatched() {
        Version version = PackageVersion.VERSION;
        boolean patched = (version.getMajorVersion() == 2 && version.getMinorVersion() == 21 && version.getPatchLevel() >= 10)
                || (version.getMajorVersion() == 2 && version.getMinorVersion() == 23 && version.getPatchLevel() >= 1)
                || (version.getMajorVersion() == 2 && version.getMinorVersion() > 23)
                || (version.getMajorVersion() > 2);
        Assert.assertTrue("Expected jackson-databind fixed for CVE-2026-142546 (2.21.10+ or 2.23.1+), found " + version,
                patched);
    }

    @Test(timeout = 5000)
    public void testNestedPolymorphicTypeIdLastDeserializesEfficiently() throws Exception {
        int depth = 200;
        StringBuilder leafPayload = new StringBuilder();
        for (int i = 0; i < 4096; i++) {
            leafPayload.append('a');
        }

        StringBuilder json = new StringBuilder();
        for (int i = 0; i < depth; i++) {
            json.append("{\"children\":[");
        }
        json.append("{\"payload\":\"").append(leafPayload).append("\",\"@type\":\"leaf\"}");
        for (int i = 0; i < depth; i++) {
            json.append("],\"@type\":\"branch\"}");
        }

        ObjectMapper mapper = new ObjectMapper();
        PolyNode root = mapper.readValue(json.toString(), PolyNode.class);

        PolyNode current = root;
        for (int i = 0; i < depth; i++) {
            Assert.assertTrue(current instanceof BranchNode);
            BranchNode branch = (BranchNode) current;
            Assert.assertNotNull(branch.children);
            Assert.assertEquals(1, branch.children.size());
            current = branch.children.get(0);
        }
        Assert.assertTrue(current instanceof LeafNode);
        Assert.assertEquals(4096, ((LeafNode) current).payload.length());
    }

    @Test
    public void testTopicMetadataDeserialization() throws Exception {
        String json = "{\"topic\":\"HomeOxygenTherapy\",\"payers\":[\"cms\"],\"fhirVersions\":[\"R4\"],"
                + "\"mappings\":[{\"codeSystem\":\"hcpcs\",\"codes\":[\"E0424\"]}]}";
        ObjectMapper mapper = new ObjectMapper();
        TopicMetadata metadata = mapper.readValue(json, TopicMetadata.class);
        Assert.assertEquals("HomeOxygenTherapy", metadata.getTopic());
        Assert.assertEquals(1, metadata.getMappings().length);
        Assert.assertEquals("hcpcs", metadata.getMappings()[0].getCodeSystem());
        Assert.assertEquals(Collections.singletonList("E0424"),
                Collections.singletonList(metadata.getMappings()[0].getCodes()[0]));
    }

    @Test
    public void testRequestMappingTableDeserialization() throws Exception {
        try (InputStream in = Thread.currentThread().getContextClassLoader()
                .getResourceAsStream("requestMappingTable.json")) {
            Assert.assertNotNull("requestMappingTable.json should be on classpath", in);
            ObjectMapper mapper = new ObjectMapper();
            List<RequestMapping> mappings = mapper.readValue(in, new TypeReference<List<RequestMapping>>() {});
            Assert.assertEquals(2, mappings.size());
            Assert.assertEquals("73722", mappings.get(0).getProductOrService().getCode());
            Assert.assertEquals("http://www.ama-assn.org/go/cpt", mappings.get(0).getProductOrService().getSystem());
        }

        ItemComponent item = new ItemComponent();
        item.setProductOrService(new CodeableConcept().addCoding(
                new Coding().setCode("73722").setSystem("http://www.ama-assn.org/go/cpt")));
        Assert.assertTrue(ClaimResponseFactory.ItemRequiresFollowup(item));
        RequestMapping matched = ClaimResponseFactory.GetRequestMapping(item);
        Assert.assertNotNull(matched.getContentModifier());
        Assert.assertEquals("18748-4", matched.getContentModifier().getCode());
    }
}
