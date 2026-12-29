package com.ecclesiaflow.platform.web.text;

import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdScalarDeserializer;
import tools.jackson.databind.deser.jdk.StringDeserializer;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.type.LogicalType;

/** Every string a request body carries goes through {@link TextInputGuard}, whatever object holds it. */
public final class TextInputGuardModule extends SimpleModule {

    public TextInputGuardModule() {
        super("ecclesiaflow-text-input-guard");
        addDeserializer(String.class, new GuardedStringDeserializer());
    }

    static final class GuardedStringDeserializer extends StdScalarDeserializer<String> {

        GuardedStringDeserializer() {
            super(String.class);
        }

        @Override
        public String deserialize(JsonParser parser, DeserializationContext context) {
            return TextInputGuard.clean(StringDeserializer.instance.deserialize(parser, context));
        }

        @Override
        public LogicalType logicalType() {
            return LogicalType.Textual;
        }

        @Override
        public boolean isCachable() {
            return true;
        }
    }
}
