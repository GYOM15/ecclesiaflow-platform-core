package com.ecclesiaflow.grpc.events.church;

import com.ecclesiaflow.grpc.events.EventOptionsProto;
import com.ecclesiaflow.grpc.events.EventRoutes;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.Descriptors.FieldDescriptor.Type;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * The removal names the church and its announcements, never their words nor whoever wrote or erased them.
 * Asserted on the descriptor, so a field added to the .proto fails here before any consumer sees it.
 */
@DisplayName("AnnouncementsRemovedEvent - wire contract")
class AnnouncementsRemovedEventTest {

    private static final Descriptor EVENT = AnnouncementsRemovedEvent.getDescriptor();

    @Test
    @DisplayName("It carries exactly the envelope, one church and the ids of its announcements")
    void fields() {
        assertThat(EVENT.getFields())
                .extracting(FieldDescriptor::getName, FieldDescriptor::getNumber, FieldDescriptor::getType,
                        FieldDescriptor::isRepeated)
                .containsExactly(
                        tuple("event_id", 1, Type.STRING, false),
                        tuple("occurred_at_epoch_ms", 2, Type.INT64, false),
                        tuple("church_id", 3, Type.STRING, false),
                        tuple("announcement_ids", 4, Type.STRING, true));
        assertThat(EVENT.getNestedTypes()).isEmpty();
        assertThat(EVENT.getEnumTypes()).isEmpty();
        assertThat(EVENT.getOneofs()).isEmpty();
    }

    @Test
    @DisplayName("It declares one key of church's, the one EventRoutes names")
    void routingKey() {
        assertThat(EVENT.getOptions().getExtension(EventOptionsProto.routingKeys))
                .containsExactly(EventRoutes.CHURCH_ANNOUNCEMENT_REMOVED_V1);
    }
}
