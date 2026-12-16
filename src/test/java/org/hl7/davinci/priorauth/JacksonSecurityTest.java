package org.hl7.davinci.priorauth;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.InvalidDefinitionException;
import com.fasterxml.jackson.databind.exc.InvalidTypeIdException;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.Assert;
import org.junit.Test;

public class JacksonSecurityTest {

    static class UnsafeDeductionHolder {
        @JsonTypeInfo(use = JsonTypeInfo.Id.DEDUCTION)
        public Object value;
    }

    @Test
    public void testDeductionRejectsArrayTypeIdOnUnsafeBaseType() {
        ObjectMapper mapper = JsonMapper.builder()
                .enable(MapperFeature.BLOCK_UNSAFE_POLYMORPHIC_BASE_TYPES)
                .build();

        String maliciousJson = "{\"value\":[\"java.util.HashMap\",{}]}";
        try {
            mapper.readValue(maliciousJson, UnsafeDeductionHolder.class);
            Assert.fail("Expected rejection of array type id on Id.DEDUCTION property (CVE-2026-150521)");
        } catch (InvalidTypeIdException | InvalidDefinitionException expected) {
            Assert.assertNotNull(expected.getMessage());
        } catch (Exception e) {
            Assert.fail("Expected InvalidTypeIdException or InvalidDefinitionException, got: "
                    + e.getClass().getName() + ": " + e.getMessage());
        }
    }
}
