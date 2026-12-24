package com.fasterxml.jackson.databind.views;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonView;

import com.fasterxml.jackson.databind.BaseMapTest;
import com.fasterxml.jackson.databind.ObjectMapper;

// [databind#5969]: @JsonView bypass for setterless creator properties.
//
// The regular-property buffering branch of BeanDeserializer._deserializeUsingPropertyBased()
// had no `prop.visibleInView(activeView)` check, so a collection annotated
// `@JsonView(Admin.class)` could still be populated when deserializing under a
// non-Admin view via a class with a `@JsonCreator` constructor.
public class SetterlessViewBypass5969Test extends BaseMapTest
{
    static class PublicView {}
    static class AdminView extends PublicView {}

    public static class CreatorBean {
        @JsonView(PublicView.class)
        private String name;

        // No setter; @JsonView(AdminView) means it must be invisible in PublicView.
        @JsonView(AdminView.class)
        private final List<String> roles = new ArrayList<String>();

        @JsonCreator
        public CreatorBean(@JsonProperty("name") @JsonView(PublicView.class) String name) {
            this.name = name;
        }

        @JsonView(PublicView.class)
        public String getName() { return name; }

        @JsonView(AdminView.class)
        public List<String> getRoles() { return roles; }
    }

    private final ObjectMapper MAPPER = newJsonMapper();

    // Regular case: Admin view should populate both name and roles.
    public void testAdminView_negativeControl() throws Exception {
        CreatorBean result = MAPPER
                .readerWithView(AdminView.class)
                .forType(CreatorBean.class)
                .readValue("{\"name\":\"alice\",\"roles\":[\"admin\"]}");
        assertEquals("alice", result.getName());
        assertEquals(Arrays.asList("admin"), result.getRoles());
    }

    // Formerly failing case: roles appears BEFORE the creator property "name", forcing the
    // regular-property buffering path. Under PublicView, roles must remain empty.
    public void testSetterlessViewBypassInCreatorDeser() throws Exception {
        CreatorBean result = MAPPER
                .readerWithView(PublicView.class)
                .forType(CreatorBean.class)
                .readValue("{\"roles\":[\"admin\"],\"name\":\"alice\"}");

        assertEquals("alice", result.getName());
        assertTrue("[databind#5969] property @JsonView(AdminView) was "
                + "populated in PublicView via buffer path. roles = " + result.getRoles(),
                result.getRoles().isEmpty());
    }

    // Formerly failing case: roles appears AFTER the creator property.
    public void testSetterlessViewBypass_rolesAfterCreator() throws Exception {
        CreatorBean result = MAPPER
                .readerWithView(PublicView.class)
                .forType(CreatorBean.class)
                .readValue("{\"name\":\"alice\",\"roles\":[\"admin\"]}");

        assertEquals("alice", result.getName());
        assertTrue("[databind#5969] roles populated in PublicView. roles = " + result.getRoles(),
                result.getRoles().isEmpty());
    }
}
