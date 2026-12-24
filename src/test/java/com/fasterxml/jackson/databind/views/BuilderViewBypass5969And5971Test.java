package com.fasterxml.jackson.databind.views;

import com.fasterxml.jackson.annotation.*;
import com.fasterxml.jackson.databind.BaseMapTest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;

// [databind#5969] / [databind#5971]: `@JsonView` must be honored for properties
// buffered during property-based-creator collection, for builder-based POJOs
// (and the regular bean path, sibling of #5969).
public class BuilderViewBypass5969And5971Test extends BaseMapTest
{
    static class PublicV { }
    static class AdminV extends PublicV { }

    // Builder-based POJO with a 2-arg property-based creator so the creator is
    // not complete after the first property.
    @JsonDeserialize(builder = User.Builder.class)
    static class User {
        @JsonView(PublicV.class) public final String name;
        @JsonView(PublicV.class) public final String city;
        @JsonView(AdminV.class)  public final String password;

        private User(String n, String c, String p) { name = n; city = c; password = p; }

        @JsonPOJOBuilder(withPrefix = "")
        static class Builder {
            String name, city, password;

            @JsonCreator
            public Builder(@JsonProperty("name") String n, @JsonProperty("city") String c) {
                name = n; city = c;
            }
            @JsonView(PublicV.class) public Builder name(String n)     { name = n; return this; }
            @JsonView(PublicV.class) public Builder city(String c)     { city = c; return this; }
            @JsonView(AdminV.class)  public Builder password(String p) { password = p; return this; }
            public User build() { return new User(name, city, password); }
        }
    }

    // Regular (non-builder) POJO with a 2-arg property-based creator and a
    // view-restricted setter -- sibling case (#5969).
    static class Bean {
        public String name, city;
        protected String password;

        @JsonCreator
        public Bean(@JsonProperty("name") String n, @JsonProperty("city") String c) {
            name = n; city = c;
        }
        @JsonView(AdminV.class)
        public void setPassword(String p) { password = p; }
    }

    // Value for `@JsonUnwrapped` properties: presence of one forces the
    // "property-based creator WITH unwrapped" code paths.
    public static class Extra {
        public String note;
    }

    // Regular (non-builder) POJO with a 2-arg property-based creator, one
    // view-restricted creator parameter (#5971), a view-restricted setter (#5969)
    // and an `@JsonUnwrapped` property
    static class UnwrappedBean {
        final String name;
        final String role;
        protected String password;

        @JsonUnwrapped
        public Extra extra;

        @JsonCreator
        public UnwrappedBean(@JsonProperty("name") String n,
                @JsonProperty("role") @JsonView(AdminV.class) String r) {
            name = n; role = r;
        }
        @JsonView(AdminV.class)
        public void setPassword(String p) { password = p; }
    }

    // Builder-based variant of `UnwrappedBean`
    @JsonDeserialize(builder = UnwrappedUser.Builder.class)
    static class UnwrappedUser {
        final String name, role, password;
        final Extra extra;

        UnwrappedUser(Builder b) {
            name = b.name; role = b.role; password = b.password; extra = b.extra;
        }

        @JsonPOJOBuilder(withPrefix = "set")
        static class Builder {
            String name, role, password;
            Extra extra;

            @JsonCreator
            public Builder(@JsonProperty("name") String n,
                    @JsonProperty("role") @JsonView(AdminV.class) String r) {
                name = n; role = r;
            }
            @JsonView(AdminV.class)
            public Builder setPassword(String p) { password = p; return this; }

            @JsonUnwrapped
            public Builder setExtra(Extra e) { extra = e; return this; }

            public UnwrappedUser build() { return new UnwrappedUser(this); }
        }
    }

    private final ObjectMapper MAPPER = newJsonMapper();

    public void testBuilderViewHonoredBetweenCreatorProps() throws Exception {
        // password placed BETWEEN the two creator props -> hits the buffering branch
        String json = a2q("{'name':'alice','password':'BYPASS','city':'NY'}");
        User u = MAPPER.readerFor(User.class).withView(PublicV.class).readValue(json);
        assertEquals("alice", u.name);
        assertEquals("NY", u.city);
        assertNull("password should be hidden by active view", u.password);
    }

    public void testBuilderViewHonoredAfterCreatorProps() throws Exception {
        String json = a2q("{'name':'alice','city':'NY','password':'BYPASS'}");
        User u = MAPPER.readerFor(User.class).withView(PublicV.class).readValue(json);
        assertNull("password should be hidden by active view", u.password);
    }

    public void testBuilderAdminViewStillWrites() throws Exception {
        String json = a2q("{'name':'alice','password':'OK','city':'NY'}");
        User u = MAPPER.readerFor(User.class).withView(AdminV.class).readValue(json);
        assertEquals("password should be writable under AdminV", "OK", u.password);
    }

    public void testBeanViewHonoredBetweenCreatorProps() throws Exception {
        String json = a2q("{'name':'alice','password':'BYPASS','city':'NY'}");
        Bean b = MAPPER.readerFor(Bean.class).withView(PublicV.class).readValue(json);
        assertEquals("alice", b.name);
        assertNull("password should be hidden by active view", b.password);
    }

    public void testBeanAdminViewStillWrites() throws Exception {
        String json = a2q("{'name':'alice','password':'OK','city':'NY'}");
        Bean b = MAPPER.readerFor(Bean.class).withView(AdminV.class).readValue(json);
        assertEquals("password should be writable under AdminV", "OK", b.password);
    }

    // [databind#5971]: view-restricted creator parameter, with `@JsonUnwrapped`
    public void testUnwrappedBeanCreatorViewHonored() throws Exception {
        String json = a2q("{'role':'ADMIN','name':'alice','note':'n'}");
        UnwrappedBean b = MAPPER.readerFor(UnwrappedBean.class).withView(PublicV.class).readValue(json);
        assertEquals("alice", b.name);
        assertNull("role should be hidden by active view", b.role);
        assertNotNull(b.extra);
        assertEquals("n", b.extra.note);
    }

    // [databind#5969]: view-restricted setter buffered before creator completes,
    // with `@JsonUnwrapped`
    public void testUnwrappedBeanPropertyViewHonored() throws Exception {
        String json = a2q("{'password':'BYPASS','name':'alice','note':'n'}");
        UnwrappedBean b = MAPPER.readerFor(UnwrappedBean.class).withView(PublicV.class).readValue(json);
        assertEquals("alice", b.name);
        assertNull("password should be hidden by active view", b.password);
        assertNotNull(b.extra);
        assertEquals("n", b.extra.note);
    }

    public void testUnwrappedBeanAdminViewStillWrites() throws Exception {
        String json = a2q("{'role':'ADMIN','password':'OK','name':'alice','note':'n'}");
        UnwrappedBean b = MAPPER.readerFor(UnwrappedBean.class).withView(AdminV.class).readValue(json);
        assertEquals("alice", b.name);
        assertEquals("role should be writable under AdminV", "ADMIN", b.role);
        assertEquals("password should be writable under AdminV", "OK", b.password);
        assertNotNull(b.extra);
        assertEquals("n", b.extra.note);
    }

    // [databind#5971]: view-restricted creator parameter, Builder with `@JsonUnwrapped`
    public void testUnwrappedBuilderCreatorViewHonored() throws Exception {
        String json = a2q("{'role':'ADMIN','name':'alice','note':'n'}");
        UnwrappedUser u = MAPPER.readerFor(UnwrappedUser.class).withView(PublicV.class).readValue(json);
        assertEquals("alice", u.name);
        assertNull("role should be hidden by active view", u.role);
        assertNotNull(u.extra);
        assertEquals("n", u.extra.note);
    }

    // [databind#5969]: view-restricted setter buffered before creator completes,
    // Builder with `@JsonUnwrapped`
    public void testUnwrappedBuilderPropertyViewHonored() throws Exception {
        String json = a2q("{'password':'BYPASS','name':'alice','note':'n'}");
        UnwrappedUser u = MAPPER.readerFor(UnwrappedUser.class).withView(PublicV.class).readValue(json);
        assertEquals("alice", u.name);
        assertNull("password should be hidden by active view", u.password);
        assertNotNull(u.extra);
        assertEquals("n", u.extra.note);
    }

    public void testUnwrappedBuilderAdminViewStillWrites() throws Exception {
        String json = a2q("{'role':'ADMIN','password':'OK','name':'alice','note':'n'}");
        UnwrappedUser u = MAPPER.readerFor(UnwrappedUser.class).withView(AdminV.class).readValue(json);
        assertEquals("alice", u.name);
        assertEquals("role should be writable under AdminV", "ADMIN", u.role);
        assertEquals("password should be writable under AdminV", "OK", u.password);
        assertNotNull(u.extra);
        assertEquals("n", u.extra.note);
    }
}
