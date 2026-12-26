package com.ecclesiaflow.grpc.events.church;

import com.ecclesiaflow.grpc.events.EventOptionsProto;
import com.ecclesiaflow.grpc.events.EventRoutes;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.Descriptors.FieldDescriptor.JavaType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * A church's closure tells its consumers which church, why, as a code, and when the grace period ends: nothing about
 * a person, the owner who asked included, and no free text. Asserted on the descriptor, so a field added to the
 * .proto fails here before any consumer sees it.
 */
@DisplayName("ChurchClosureRequestedEvent, ChurchClosureCancelledEvent and ChurchClosedEvent - wire contract")
class ChurchClosureEventsTest {

    private static final Pattern PERSONAL_OR_TEXT = Pattern.compile(
            ".*(name|email|phone|address|text|comment|note|message|detail|user|member|owner|requested_by).*",
            Pattern.CASE_INSENSITIVE);

    private static final List<Descriptor> EVENTS = List.of(ChurchClosureRequestedEvent.getDescriptor(),
            ChurchClosureCancelledEvent.getDescriptor(), ChurchClosedEvent.getDescriptor());

    @Test
    @DisplayName("A request carries the envelope, the church, an open reason code and the end of the grace period")
    void requestFields() {
        assertThat(ChurchClosureRequestedEvent.getDescriptor().getFields())
                .extracting(FieldDescriptor::getName, FieldDescriptor::getNumber, FieldDescriptor::getJavaType)
                .containsExactly(
                        tuple("event_id", 1, JavaType.STRING),
                        tuple("occurred_at_epoch_ms", 2, JavaType.LONG),
                        tuple("church_id", 3, JavaType.STRING),
                        tuple("reason_code", 4, JavaType.STRING),
                        tuple("due_at_epoch_ms", 5, JavaType.LONG));
    }

    @Test
    @DisplayName("A cancellation and the end carry exactly the envelope, the church and an open reason code")
    void cancellationAndEndFields() {
        assertThat(List.of(ChurchClosureCancelledEvent.getDescriptor(), ChurchClosedEvent.getDescriptor()))
                .allSatisfy(event -> assertThat(event.getFields())
                        .extracting(FieldDescriptor::getName, FieldDescriptor::getNumber, FieldDescriptor::getJavaType)
                        .containsExactly(
                                tuple("event_id", 1, JavaType.STRING),
                                tuple("occurred_at_epoch_ms", 2, JavaType.LONG),
                                tuple("church_id", 3, JavaType.STRING),
                                tuple("reason_code", 4, JavaType.STRING)));
    }

    @Test
    @DisplayName("None declares a personal or free-text field, a nested type, an enum or a oneof")
    void nothingElse() {
        assertThat(EVENTS).allSatisfy(event -> {
            assertThat(event.getFields()).extracting(FieldDescriptor::getName)
                    .noneMatch(name -> PERSONAL_OR_TEXT.matcher(name).matches());
            assertThat(event.getNestedTypes()).isEmpty();
            assertThat(event.getEnumTypes()).isEmpty();
            assertThat(event.getOneofs()).isEmpty();
        });
    }

    @Test
    @DisplayName("Each declares one key of church's, the one EventRoutes names")
    void routingKeys() {
        assertThat(routingKeys(ChurchClosureRequestedEvent.getDescriptor()))
                .containsExactly(EventRoutes.CHURCH_CHURCH_CLOSURE_REQUESTED_V1);
        assertThat(routingKeys(ChurchClosureCancelledEvent.getDescriptor()))
                .containsExactly(EventRoutes.CHURCH_CHURCH_CLOSURE_CANCELLED_V1);
        assertThat(routingKeys(ChurchClosedEvent.getDescriptor()))
                .containsExactly(EventRoutes.CHURCH_CHURCH_CLOSED_V1);
        assertThat(routingKeys(ChurchClosedMemberNamesEvent.getDescriptor()))
                .containsExactly(EventRoutes.CHURCH_CHURCH_CLOSED_MEMBER_NAMES_V1);
    }

    @Test
    @DisplayName("The names travel apart, on a key of their own: an id and a name each, nothing else of a person")
    void memberNames() {
        assertThat(ChurchClosedMemberNamesEvent.getDescriptor().getFields())
                .extracting(FieldDescriptor::getName, FieldDescriptor::getNumber, FieldDescriptor::isRepeated)
                .containsExactly(
                        tuple("event_id", 1, false),
                        tuple("occurred_at_epoch_ms", 2, false),
                        tuple("church_id", 3, false),
                        tuple("names", 4, true));
        assertThat(ChurchClosedMemberNamesEvent.MemberName.getDescriptor().getFields())
                .extracting(FieldDescriptor::getName, FieldDescriptor::getNumber, FieldDescriptor::getJavaType)
                .containsExactly(
                        tuple("member_user_id", 1, JavaType.STRING),
                        tuple("member_display_name", 2, JavaType.STRING));
    }

    private static List<String> routingKeys(Descriptor event) {
        return event.getOptions().getExtension(EventOptionsProto.routingKeys);
    }
}
