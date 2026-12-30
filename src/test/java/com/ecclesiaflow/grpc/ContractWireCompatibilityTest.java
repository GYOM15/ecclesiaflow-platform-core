package com.ecclesiaflow.grpc;

import com.ecclesiaflow.grpc.appointments.AppointmentsAdminServiceProto;
import com.ecclesiaflow.grpc.appointments.AppointmentsNoticeServiceProto;
import com.ecclesiaflow.grpc.auth.AuthServiceProto;
import com.ecclesiaflow.grpc.bible.BibleMeaningServiceProto;
import com.ecclesiaflow.grpc.bible.BiblePassageServiceProto;
import com.ecclesiaflow.grpc.billing.BillingCreditServiceProto;
import com.ecclesiaflow.grpc.billing.BillingEntitlementServiceProto;
import com.ecclesiaflow.grpc.church.ChurchServiceProto;
import com.ecclesiaflow.grpc.email.EmailQueueMessage;
import com.ecclesiaflow.grpc.email.EmailServiceProto;
import com.ecclesiaflow.grpc.events.EventOptionsProto;
import com.ecclesiaflow.grpc.events.EventRoutes;
import com.ecclesiaflow.grpc.events.appointments.AppointmentBookedEvent;
import com.ecclesiaflow.grpc.events.appointments.AppointmentCancelledEvent;
import com.ecclesiaflow.grpc.events.appointments.AppointmentConfirmedEvent;
import com.ecclesiaflow.grpc.events.appointments.AppointmentMoveRequestedEvent;
import com.ecclesiaflow.grpc.events.appointments.AppointmentMovedEvent;
import com.ecclesiaflow.grpc.events.appointments.AppointmentReminderDueEvent;
import com.ecclesiaflow.grpc.events.appointments.AppointmentsDomainEventsProto;
import com.ecclesiaflow.grpc.events.appointments.CalendarDelegateAddedEvent;
import com.ecclesiaflow.grpc.events.appointments.CalendarDelegateRemovedEvent;
import com.ecclesiaflow.grpc.events.auth.AccountSessionsRevokedEvent;
import com.ecclesiaflow.grpc.events.auth.AuthDomainEventsProto;
import com.ecclesiaflow.grpc.events.auth.ExistingAccountNoticeEvent;
import com.ecclesiaflow.grpc.events.auth.SetupTokenIssuedEvent;
import com.ecclesiaflow.grpc.events.auth.TwoFactorRemovedEvent;
import com.ecclesiaflow.grpc.events.billing.BillingDomainEventsProto;
import com.ecclesiaflow.grpc.events.billing.BillingNoticeEvent;
import com.ecclesiaflow.grpc.events.billing.ChurchEntitlementChangedEvent;
import com.ecclesiaflow.grpc.events.chat.ChatDomainEventsProto;
import com.ecclesiaflow.grpc.events.chat.ChatMessagePostedEvent;
import com.ecclesiaflow.grpc.events.church.AnnouncementsRemovedEvent;
import com.ecclesiaflow.grpc.events.church.ChurchActivatedEvent;
import com.ecclesiaflow.grpc.events.church.ChurchAppointmentSettingsChangedEvent;
import com.ecclesiaflow.grpc.events.church.ChurchClosedEvent;
import com.ecclesiaflow.grpc.events.church.ChurchClosedMemberNamesEvent;
import com.ecclesiaflow.grpc.events.church.ChurchClosureCancelledEvent;
import com.ecclesiaflow.grpc.events.church.ChurchClosureEventsProto;
import com.ecclesiaflow.grpc.events.church.ChurchClosureRequestedEvent;
import com.ecclesiaflow.grpc.events.church.ChurchDomainEventsProto;
import com.ecclesiaflow.grpc.events.church.ChurchInvitationCreatedEvent;
import com.ecclesiaflow.grpc.events.church.ChurchOwnershipTransferredEvent;
import com.ecclesiaflow.grpc.events.church.ChurchPublicIdentityChangedEvent;
import com.ecclesiaflow.grpc.events.church.ChurchSuspendedEvent;
import com.ecclesiaflow.grpc.events.church.ChurchSuspensionEventsProto;
import com.ecclesiaflow.grpc.events.church.ChurchSuspensionLiftedEvent;
import com.ecclesiaflow.grpc.events.church.MemberAddedToGroupEvent;
import com.ecclesiaflow.grpc.events.church.MemberAdmittedToChurchEvent;
import com.ecclesiaflow.grpc.events.church.MemberCapabilitiesChangedEvent;
import com.ecclesiaflow.grpc.events.church.MemberRemovedFromChurchEvent;
import com.ecclesiaflow.grpc.events.church.MemberRemovedFromGroupEvent;
import com.ecclesiaflow.grpc.events.church.NotificationCreatedEvent;
import com.ecclesiaflow.grpc.events.members.MemberAnonymizedEvent;
import com.ecclesiaflow.grpc.events.members.MemberContactsErasedEvent;
import com.ecclesiaflow.grpc.events.members.MemberDeactivatedEvent;
import com.ecclesiaflow.grpc.events.members.MemberProfileChangedEvent;
import com.ecclesiaflow.grpc.events.members.MemberReactivatedEvent;
import com.ecclesiaflow.grpc.events.members.MemberSuspendedEvent;
import com.ecclesiaflow.grpc.events.members.MemberSuspensionLiftedEvent;
import com.ecclesiaflow.grpc.events.members.MembersDomainEventsProto;
import com.ecclesiaflow.grpc.events.moderation.ContentReportedEvent;
import com.ecclesiaflow.grpc.events.moderation.ModerationActionTakenEvent;
import com.ecclesiaflow.grpc.events.moderation.ModerationDomainEventsProto;
import com.ecclesiaflow.grpc.events.payments.MerchantAccountChangedEvent;
import com.ecclesiaflow.grpc.events.payments.PaymentDisputedEvent;
import com.ecclesiaflow.grpc.events.payments.PaymentFailedEvent;
import com.ecclesiaflow.grpc.events.payments.PaymentRefundedEvent;
import com.ecclesiaflow.grpc.events.payments.PaymentSucceededEvent;
import com.ecclesiaflow.grpc.events.payments.PaymentsDomainEventsProto;
import com.ecclesiaflow.grpc.events.payments.PayoutChangedEvent;
import com.ecclesiaflow.grpc.events.payments.PayoutHoldChangedEvent;
import com.ecclesiaflow.grpc.events.payments.ProviderStatusChangedEvent;
import com.ecclesiaflow.grpc.members.MembersServiceProto;
import com.ecclesiaflow.grpc.payments.PaymentsServiceProto;
import com.google.protobuf.DescriptorProtos.DescriptorProto;
import com.google.protobuf.DescriptorProtos.EnumDescriptorProto;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Descriptors.EnumDescriptor;
import com.google.protobuf.Descriptors.EnumValueDescriptor;
import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.Descriptors.FileDescriptor;
import com.google.protobuf.Descriptors.MethodDescriptor;
import com.google.protobuf.Descriptors.ServiceDescriptor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Services deployed at different versions talk to each other, so what the contracts put on the wire
 * may only grow. A failure here is a wire change: add the new field to the snapshot, never edit a
 * line that is already in it.
 */
class ContractWireCompatibilityTest {

    static final List<FileDescriptor> CONTRACTS = List.of(
            AuthServiceProto.getDescriptor(),
            ChurchServiceProto.getDescriptor(),
            MembersServiceProto.getDescriptor(),
            EmailServiceProto.getDescriptor(),
            EventOptionsProto.getDescriptor(),
            AuthDomainEventsProto.getDescriptor(),
            ChurchDomainEventsProto.getDescriptor(),
            MembersDomainEventsProto.getDescriptor(),
            ChatDomainEventsProto.getDescriptor(),
            ModerationDomainEventsProto.getDescriptor(),
            BillingCreditServiceProto.getDescriptor(),
            BillingDomainEventsProto.getDescriptor(),
            BillingEntitlementServiceProto.getDescriptor(),
            AppointmentsDomainEventsProto.getDescriptor(),
            PaymentsServiceProto.getDescriptor(),
            PaymentsDomainEventsProto.getDescriptor(),
            AppointmentsNoticeServiceProto.getDescriptor(),
            AppointmentsAdminServiceProto.getDescriptor(),
            ChurchSuspensionEventsProto.getDescriptor(),
            ChurchClosureEventsProto.getDescriptor(),
            BiblePassageServiceProto.getDescriptor(),
            BibleMeaningServiceProto.getDescriptor());

    private static final Path PROTO_ROOT = Path.of("src/main/proto");

    private static final String EVENTS_DIRECTORY = "ecclesiaflow/events/";

    // Its event_id came later, at number 3: a notice from an older auth build cannot be deduplicated.
    private static final List<String> ENVELOPE_EXCEPTIONS =
            List.of("ecclesiaflow.events.auth.v1.ExistingAccountNoticeEvent");

    // Published before the <module>.<aggregate>.<fact>.v<n> rule; a key never changes, so they keep their form.
    private static final Set<String> UNVERSIONED_KEYS = Set.of(
            "members.profile.changed",
            "members.profile.anonymized",
            "members.contacts.erased",
            "members.account.deactivated",
            "members.account.reactivated");

    private static final Pattern VERSIONED_KEY = Pattern.compile(
            "(auth|church|members|chat|communication|billing|appointments|payments)\\.[a-z][a-z0-9-]*\\.[a-z][a-z0-9-]*\\.v[1-9][0-9]*");

    @Test
    @DisplayName("Packages, RPCs, field numbers and types match what the deployed services exchange")
    void contractsMatchTheWire() {
        assertThat(snapshot()).isEqualTo(WIRE);
    }

    @Test
    @DisplayName("Every .proto file of the library is pinned here")
    void everyContractFileIsPinned() throws IOException {
        try (Stream<Path> files = Files.walk(PROTO_ROOT)) {
            assertThat(files.filter(path -> path.toString().endsWith(".proto"))
                    .map(path -> PROTO_ROOT.relativize(path).toString().replace('\\', '/')))
                    .containsExactlyInAnyOrderElementsOf(
                            CONTRACTS.stream().map(FileDescriptor::getName).toList());
        }
    }

    @Test
    @DisplayName("Every event message opens with event_id = 1 and occurred_at_epoch_ms = 2, one exception frozen")
    void everyEventCarriesTheEnvelope() {
        assertThat(events().stream().filter(event -> !hasEnvelope(event)).map(Descriptor::getFullName))
                .containsExactlyElementsOf(ENVELOPE_EXCEPTIONS);
    }

    @Test
    @DisplayName("Every event message declares its routing keys, one per publishing module")
    void everyEventDeclaresItsRoutingKeys() {
        assertThat(events()).allSatisfy(event -> {
            List<String> keys = routingKeys(event);
            assertThat(keys).as(event.getFullName()).isNotEmpty().doesNotHaveDuplicates();
            assertThat(keys.stream().map(key -> key.substring(0, key.indexOf('.'))))
                    .as("publishing modules of " + event.getFullName()).doesNotHaveDuplicates();
        });
    }

    @Test
    @DisplayName("A routing key belongs to one message and never changes")
    void routingKeysAreOwnedOnceAndFrozen() {
        Map<String, List<String>> owners = new LinkedHashMap<>();
        events().forEach(event -> routingKeys(event).forEach(key ->
                owners.computeIfAbsent(key, k -> new ArrayList<>()).add(event.getFullName())));

        assertThat(owners).allSatisfy((key, messages) -> assertThat(messages).as(key).hasSize(1));
        assertThat(routes()).isEqualTo(ROUTES);
    }

    @Test
    @DisplayName("A new routing key reads <module>.<aggregate>.<fact>.v<n>; the unversioned ones are frozen")
    void routingKeysFollowTheNamingRule() {
        assertThat(allRoutingKeys().stream().filter(key -> !VERSIONED_KEY.matcher(key).matches()))
                .containsExactlyInAnyOrderElementsOf(UNVERSIONED_KEYS);
    }

    @Test
    @DisplayName("EventRoutes holds one constant per declared routing key, named after it")
    void eventRoutesMirrorsTheDeclaredKeys() throws IllegalAccessException {
        Map<String, String> constants = new TreeMap<>();
        for (Field field : EventRoutes.class.getDeclaredFields()) {
            int modifiers = field.getModifiers();
            if (!field.isSynthetic()) {
                assertThat(Modifier.isPublic(modifiers) && Modifier.isStatic(modifiers)
                        && Modifier.isFinal(modifiers) && field.getType() == String.class)
                        .as(field.getName()).isTrue();
                constants.put(field.getName(), (String) field.get(null));
            }
        }

        assertThat(constants).isEqualTo(allRoutingKeys().stream()
                .collect(Collectors.toMap(ContractWireCompatibilityTest::constantName, key -> key,
                        (first, second) -> {
                            throw new IllegalStateException("two keys share the constant of " + first);
                        },
                        TreeMap::new)));
    }

    @Test
    @DisplayName("Messages sent over RabbitMQ keep the class name their consumers resolve from __TypeId__")
    void queuedMessagesKeepTheirJavaNames() {
        assertThat(List.of(SetupTokenIssuedEvent.class, ExistingAccountNoticeEvent.class, TwoFactorRemovedEvent.class,
                ChurchInvitationCreatedEvent.class, MemberRemovedFromChurchEvent.class,
                MemberAdmittedToChurchEvent.class, MemberAddedToGroupEvent.class,
                MemberRemovedFromGroupEvent.class, MemberProfileChangedEvent.class,
                MemberAnonymizedEvent.class, MemberContactsErasedEvent.class,
                MemberDeactivatedEvent.class, MemberReactivatedEvent.class, EmailQueueMessage.class,
                AccountSessionsRevokedEvent.class, MemberSuspendedEvent.class, MemberSuspensionLiftedEvent.class,
                NotificationCreatedEvent.class, ChatMessagePostedEvent.class, ContentReportedEvent.class,
                ModerationActionTakenEvent.class, ChurchEntitlementChangedEvent.class, BillingNoticeEvent.class,
                ChurchOwnershipTransferredEvent.class, ChurchActivatedEvent.class,
                MemberCapabilitiesChangedEvent.class, ChurchPublicIdentityChangedEvent.class,
                AppointmentBookedEvent.class, AppointmentConfirmedEvent.class, AppointmentMovedEvent.class,
                AppointmentCancelledEvent.class, AppointmentReminderDueEvent.class,
                MerchantAccountChangedEvent.class, PaymentSucceededEvent.class, PaymentFailedEvent.class,
                PaymentRefundedEvent.class, PaymentDisputedEvent.class, PayoutChangedEvent.class,
                ProviderStatusChangedEvent.class, AppointmentMoveRequestedEvent.class,
                CalendarDelegateAddedEvent.class, CalendarDelegateRemovedEvent.class,
                ChurchAppointmentSettingsChangedEvent.class,
                ChurchSuspendedEvent.class, ChurchSuspensionLiftedEvent.class,
                ChurchClosureRequestedEvent.class, ChurchClosureCancelledEvent.class, ChurchClosedEvent.class,
                ChurchClosedMemberNamesEvent.class,
                PayoutHoldChangedEvent.class, AnnouncementsRemovedEvent.class))
                .extracting(Class::getName)
                .containsExactly(
                        "com.ecclesiaflow.grpc.events.auth.SetupTokenIssuedEvent",
                        "com.ecclesiaflow.grpc.events.auth.ExistingAccountNoticeEvent",
                        "com.ecclesiaflow.grpc.events.auth.TwoFactorRemovedEvent",
                        "com.ecclesiaflow.grpc.events.church.ChurchInvitationCreatedEvent",
                        "com.ecclesiaflow.grpc.events.church.MemberRemovedFromChurchEvent",
                        "com.ecclesiaflow.grpc.events.church.MemberAdmittedToChurchEvent",
                        "com.ecclesiaflow.grpc.events.church.MemberAddedToGroupEvent",
                        "com.ecclesiaflow.grpc.events.church.MemberRemovedFromGroupEvent",
                        "com.ecclesiaflow.grpc.events.members.MemberProfileChangedEvent",
                        "com.ecclesiaflow.grpc.events.members.MemberAnonymizedEvent",
                        "com.ecclesiaflow.grpc.events.members.MemberContactsErasedEvent",
                        "com.ecclesiaflow.grpc.events.members.MemberDeactivatedEvent",
                        "com.ecclesiaflow.grpc.events.members.MemberReactivatedEvent",
                        "com.ecclesiaflow.grpc.email.EmailQueueMessage",
                        "com.ecclesiaflow.grpc.events.auth.AccountSessionsRevokedEvent",
                        "com.ecclesiaflow.grpc.events.members.MemberSuspendedEvent",
                        "com.ecclesiaflow.grpc.events.members.MemberSuspensionLiftedEvent",
                        "com.ecclesiaflow.grpc.events.church.NotificationCreatedEvent",
                        "com.ecclesiaflow.grpc.events.chat.ChatMessagePostedEvent",
                        "com.ecclesiaflow.grpc.events.moderation.ContentReportedEvent",
                        "com.ecclesiaflow.grpc.events.moderation.ModerationActionTakenEvent",
                        "com.ecclesiaflow.grpc.events.billing.ChurchEntitlementChangedEvent",
                        "com.ecclesiaflow.grpc.events.billing.BillingNoticeEvent",
                        "com.ecclesiaflow.grpc.events.church.ChurchOwnershipTransferredEvent",
                        "com.ecclesiaflow.grpc.events.church.ChurchActivatedEvent",
                        "com.ecclesiaflow.grpc.events.church.MemberCapabilitiesChangedEvent",
                        "com.ecclesiaflow.grpc.events.church.ChurchPublicIdentityChangedEvent",
                        "com.ecclesiaflow.grpc.events.appointments.AppointmentBookedEvent",
                        "com.ecclesiaflow.grpc.events.appointments.AppointmentConfirmedEvent",
                        "com.ecclesiaflow.grpc.events.appointments.AppointmentMovedEvent",
                        "com.ecclesiaflow.grpc.events.appointments.AppointmentCancelledEvent",
                        "com.ecclesiaflow.grpc.events.appointments.AppointmentReminderDueEvent",
                        "com.ecclesiaflow.grpc.events.payments.MerchantAccountChangedEvent",
                        "com.ecclesiaflow.grpc.events.payments.PaymentSucceededEvent",
                        "com.ecclesiaflow.grpc.events.payments.PaymentFailedEvent",
                        "com.ecclesiaflow.grpc.events.payments.PaymentRefundedEvent",
                        "com.ecclesiaflow.grpc.events.payments.PaymentDisputedEvent",
                        "com.ecclesiaflow.grpc.events.payments.PayoutChangedEvent",
                        "com.ecclesiaflow.grpc.events.payments.ProviderStatusChangedEvent",
                        "com.ecclesiaflow.grpc.events.appointments.AppointmentMoveRequestedEvent",
                        "com.ecclesiaflow.grpc.events.appointments.CalendarDelegateAddedEvent",
                        "com.ecclesiaflow.grpc.events.appointments.CalendarDelegateRemovedEvent",
                        "com.ecclesiaflow.grpc.events.church.ChurchAppointmentSettingsChangedEvent",
                        "com.ecclesiaflow.grpc.events.church.ChurchSuspendedEvent",
                        "com.ecclesiaflow.grpc.events.church.ChurchSuspensionLiftedEvent",
                        "com.ecclesiaflow.grpc.events.church.ChurchClosureRequestedEvent",
                        "com.ecclesiaflow.grpc.events.church.ChurchClosureCancelledEvent",
                        "com.ecclesiaflow.grpc.events.church.ChurchClosedEvent",
                        "com.ecclesiaflow.grpc.events.church.ChurchClosedMemberNamesEvent",
                        "com.ecclesiaflow.grpc.events.payments.PayoutHoldChangedEvent",
                        "com.ecclesiaflow.grpc.events.church.AnnouncementsRemovedEvent");
    }

    private static List<Descriptor> events() {
        return CONTRACTS.stream()
                .filter(file -> file.getName().startsWith(EVENTS_DIRECTORY))
                .flatMap(file -> file.getMessageTypes().stream())
                .toList();
    }

    private static boolean hasEnvelope(Descriptor event) {
        FieldDescriptor id = event.findFieldByNumber(1);
        FieldDescriptor occurredAt = event.findFieldByNumber(2);
        return id != null && "event_id".equals(id.getName())
                && id.getType() == FieldDescriptor.Type.STRING && !id.isRepeated()
                && occurredAt != null && "occurred_at_epoch_ms".equals(occurredAt.getName())
                && occurredAt.getType() == FieldDescriptor.Type.INT64 && !occurredAt.isRepeated();
    }

    private static List<String> routingKeys(Descriptor event) {
        return event.getOptions().getExtension(EventOptionsProto.routingKeys);
    }

    private static Set<String> allRoutingKeys() {
        Set<String> keys = new HashSet<>();
        events().forEach(event -> keys.addAll(routingKeys(event)));
        return keys;
    }

    private static String routes() {
        StringBuilder out = new StringBuilder();
        events().forEach(event -> routingKeys(event).forEach(key ->
                out.append(key).append(' ').append(event.getFullName()).append('\n')));
        return out.toString();
    }

    private static String constantName(String key) {
        return key.toUpperCase(Locale.ROOT).replace('.', '_').replace('-', '_');
    }

    private static String snapshot() {
        StringBuilder out = new StringBuilder();
        for (FileDescriptor file : CONTRACTS) {
            out.append("file ").append(file.getName())
                    .append(" package ").append(file.getPackage())
                    .append(" java_package ").append(file.getOptions().getJavaPackage()).append('\n');
            file.getExtensions().forEach(extension -> out.append("extend ")
                    .append(extension.getContainingType().getFullName())
                    .append(' ').append(extension.getNumber())
                    .append(' ').append(typeOf(extension))
                    .append(' ').append(extension.getName()).append('\n'));
            file.getServices().forEach(service -> render(service, out));
            file.getMessageTypes().forEach(message -> render(message, out));
            file.getEnumTypes().forEach(enumType -> render(enumType, out));
        }
        return out.toString();
    }

    private static void render(ServiceDescriptor service, StringBuilder out) {
        out.append("service ").append(service.getFullName()).append('\n');
        for (MethodDescriptor method : service.getMethods()) {
            out.append("  ").append(method.getName())
                    .append(' ').append(method.getInputType().getFullName())
                    .append(" -> ").append(method.getOutputType().getFullName()).append('\n');
        }
    }

    private static void render(Descriptor message, StringBuilder out) {
        if (message.getOptions().getMapEntry()) {
            return;
        }
        out.append("message ").append(message.getFullName()).append('\n');
        for (FieldDescriptor field : message.getFields()) {
            out.append("  ").append(field.getNumber())
                    .append(' ').append(typeOf(field))
                    .append(' ').append(field.getName()).append('\n');
        }
        for (DescriptorProto.ReservedRange range : message.toProto().getReservedRangeList()) {
            reserved(range.getStart(), range.getEnd() - 1, out);
        }
        message.getNestedTypes().forEach(nested -> render(nested, out));
        message.getEnumTypes().forEach(enumType -> render(enumType, out));
    }

    private static void render(EnumDescriptor enumType, StringBuilder out) {
        out.append("enum ").append(enumType.getFullName()).append('\n');
        for (EnumValueDescriptor value : enumType.getValues()) {
            out.append("  ").append(value.getNumber()).append(' ').append(value.getName()).append('\n');
        }
        for (EnumDescriptorProto.EnumReservedRange range : enumType.toProto().getReservedRangeList()) {
            reserved(range.getStart(), range.getEnd(), out);
        }
    }

    // Message ranges end exclusive, enum ranges inclusive: both are rendered inclusive.
    private static void reserved(int first, int last, StringBuilder out) {
        out.append("  reserved ").append(first);
        if (last != first) {
            out.append('-').append(last);
        }
        out.append('\n');
    }

    private static String typeOf(FieldDescriptor field) {
        if (field.isMapField()) {
            Descriptor entry = field.getMessageType();
            return "map<" + typeOf(entry.findFieldByNumber(1)) + "," + typeOf(entry.findFieldByNumber(2)) + ">";
        }
        String type = switch (field.getJavaType()) {
            case MESSAGE -> field.getMessageType().getFullName();
            case ENUM -> field.getEnumType().getFullName();
            default -> field.getType().name().toLowerCase(Locale.ROOT);
        };
        if (field.isRepeated()) {
            return "repeated " + type;
        }
        return field.toProto().getProto3Optional() ? "optional " + type : type;
    }

    private static final String WIRE = """
            file ecclesiaflow/auth/auth_service.proto package ecclesiaflow.auth java_package com.ecclesiaflow.grpc.auth
            service ecclesiaflow.auth.AuthService
              GenerateTemporaryToken ecclesiaflow.auth.TemporaryTokenRequest -> ecclesiaflow.auth.TemporaryTokenResponse
              ProvisionUserAndIssueSetupToken ecclesiaflow.auth.ProvisionUserAndIssueSetupTokenRequest -> ecclesiaflow.auth.ProvisionUserAndIssueSetupTokenResponse
              DeleteKeycloakUser ecclesiaflow.auth.DeleteKeycloakUserRequest -> ecclesiaflow.auth.DeleteKeycloakUserResponse
              DisableKeycloakUser ecclesiaflow.auth.DisableKeycloakUserRequest -> ecclesiaflow.auth.DisableKeycloakUserResponse
              UpdateKeycloakUserEmail ecclesiaflow.auth.UpdateKeycloakUserEmailRequest -> ecclesiaflow.auth.UpdateKeycloakUserEmailResponse
              UpdateKeycloakUserName ecclesiaflow.auth.UpdateKeycloakUserNameRequest -> ecclesiaflow.auth.UpdateKeycloakUserNameResponse
              UpdateKeycloakUserLocale ecclesiaflow.auth.UpdateKeycloakUserLocaleRequest -> ecclesiaflow.auth.UpdateKeycloakUserLocaleResponse
              AssignRealmRole ecclesiaflow.auth.AssignRealmRoleRequest -> ecclesiaflow.auth.AssignRealmRoleResponse
              RevokeRealmRole ecclesiaflow.auth.RevokeRealmRoleRequest -> ecclesiaflow.auth.RevokeRealmRoleResponse
              SetChurchClaims ecclesiaflow.auth.SetChurchClaimsRequest -> ecclesiaflow.auth.SetChurchClaimsResponse
              SendExistingAccountNotice ecclesiaflow.auth.SendExistingAccountNoticeRequest -> ecclesiaflow.auth.SendExistingAccountNoticeResponse
              NoticeSignupOnAddress ecclesiaflow.auth.NoticeSignupOnAddressRequest -> ecclesiaflow.auth.NoticeSignupOnAddressResponse
              GetSignInMethods ecclesiaflow.auth.GetSignInMethodsRequest -> ecclesiaflow.auth.GetSignInMethodsResponse
              IssuePasswordSetupAction ecclesiaflow.auth.IssuePasswordSetupActionRequest -> ecclesiaflow.auth.IssuePasswordSetupActionResponse
              GetPlatformRoles ecclesiaflow.auth.GetPlatformRolesRequest -> ecclesiaflow.auth.GetPlatformRolesResponse
            message ecclesiaflow.auth.TemporaryTokenRequest
              1 string email
              2 string member_id
              3 string metadata
              4 string locale
            message ecclesiaflow.auth.TemporaryTokenResponse
              1 string temporary_token
              2 int32 expires_in_seconds
              3 string password_endpoint
            message ecclesiaflow.auth.ProvisionUserAndIssueSetupTokenRequest
              1 string email
              2 string first_name
              3 string last_name
              4 string metadata
              5 string locale
            message ecclesiaflow.auth.ProvisionUserAndIssueSetupTokenResponse
              1 string keycloak_user_id
              2 string temporary_token
              3 int32 expires_in_seconds
              4 string password_endpoint
              5 string actual_metadata
              6 bool is_replay
            message ecclesiaflow.auth.DeleteKeycloakUserRequest
              1 string keycloak_user_id
            message ecclesiaflow.auth.DeleteKeycloakUserResponse
              1 bool success
              2 string message
            message ecclesiaflow.auth.DisableKeycloakUserRequest
              1 string keycloak_user_id
            message ecclesiaflow.auth.DisableKeycloakUserResponse
              1 bool success
              2 string message
            message ecclesiaflow.auth.UpdateKeycloakUserEmailRequest
              1 string keycloak_user_id
              2 string new_email
            message ecclesiaflow.auth.UpdateKeycloakUserEmailResponse
              1 bool success
              2 string message
            message ecclesiaflow.auth.UpdateKeycloakUserNameRequest
              1 string keycloak_user_id
              2 string first_name
              3 string last_name
            message ecclesiaflow.auth.UpdateKeycloakUserNameResponse
              1 bool success
              2 string message
            message ecclesiaflow.auth.UpdateKeycloakUserLocaleRequest
              1 string keycloak_user_id
              2 string locale
            message ecclesiaflow.auth.UpdateKeycloakUserLocaleResponse
              1 bool success
              2 string message
            message ecclesiaflow.auth.AssignRealmRoleRequest
              1 string keycloak_user_id
              2 string role_name
            message ecclesiaflow.auth.AssignRealmRoleResponse
              1 bool success
              2 string message
            message ecclesiaflow.auth.RevokeRealmRoleRequest
              1 string keycloak_user_id
              2 string role_name
            message ecclesiaflow.auth.RevokeRealmRoleResponse
              1 bool success
              2 string message
            message ecclesiaflow.auth.SetChurchClaimsRequest
              1 string keycloak_user_id
              2 string church_id
              3 bool church_admin
              4 repeated string capabilities
              5 int64 capabilities_expire_at_epoch_ms
              6 optional bool two_factor_required
              7 optional bool appointments_host
              8 optional bool appointments_delegate
            message ecclesiaflow.auth.SetChurchClaimsResponse
            message ecclesiaflow.auth.SendExistingAccountNoticeRequest
              1 string keycloak_user_id
            message ecclesiaflow.auth.SendExistingAccountNoticeResponse
            message ecclesiaflow.auth.NoticeSignupOnAddressRequest
              1 string email
            message ecclesiaflow.auth.NoticeSignupOnAddressResponse
              1 bool account_exists
            message ecclesiaflow.auth.GetSignInMethodsRequest
              1 string keycloak_user_id
            message ecclesiaflow.auth.GetSignInMethodsResponse
              1 bool has_password
              2 repeated string linked_providers
              3 optional bool has_authenticator
            message ecclesiaflow.auth.IssuePasswordSetupActionRequest
              1 string member_id
              2 string email
              3 string first_name
              4 string last_name
              5 string locale
              6 string client_id
              7 string dpop_jkt
            message ecclesiaflow.auth.IssuePasswordSetupActionResponse
              1 string keycloak_user_id
              2 string action_token
              3 int64 expires_at_epoch_ms
              4 bool password_already_set
            message ecclesiaflow.auth.GetPlatformRolesRequest
              1 string keycloak_user_id
            message ecclesiaflow.auth.GetPlatformRolesResponse
              1 repeated string platform_roles
              2 bool realm_admin
            file ecclesiaflow/church/church_service.proto package ecclesiaflow.church java_package com.ecclesiaflow.grpc.church
            service ecclesiaflow.church.ChurchService
              OnSignupCompleted ecclesiaflow.church.OnSignupCompletedRequest -> ecclesiaflow.church.OnSignupCompletedResponse
              RepublishActiveMemberships ecclesiaflow.church.RepublishActiveMembershipsRequest -> ecclesiaflow.church.RepublishActiveMembershipsResponse
              CheckAccountClosure ecclesiaflow.church.CheckAccountClosureRequest -> ecclesiaflow.church.CheckAccountClosureResponse
              CanModerateGroupContent ecclesiaflow.church.CanModerateGroupContentRequest -> ecclesiaflow.church.CanModerateGroupContentResponse
              CheckBillingRight ecclesiaflow.church.CheckBillingRightRequest -> ecclesiaflow.church.CheckBillingRightResponse
              GetBillingProfile ecclesiaflow.church.GetBillingProfileRequest -> ecclesiaflow.church.GetBillingProfileResponse
              GetMemberLeaders ecclesiaflow.church.GetMemberLeadersRequest -> ecclesiaflow.church.GetMemberLeadersResponse
              ListMemberGroups ecclesiaflow.church.ListMemberGroupsRequest -> ecclesiaflow.church.ListMemberGroupsResponse
            message ecclesiaflow.church.OnSignupCompletedRequest
              1 string user_id
              2 string church_id
              3 string occurred_at
              4 int32 schema_version
            message ecclesiaflow.church.OnSignupCompletedResponse
              1 ecclesiaflow.church.ActivationStatus status
            message ecclesiaflow.church.RepublishActiveMembershipsRequest
              1 int32 schema_version
            message ecclesiaflow.church.RepublishActiveMembershipsResponse
              1 int64 republished_count
            message ecclesiaflow.church.CheckAccountClosureRequest
              1 string keycloak_user_id
            message ecclesiaflow.church.CheckAccountClosureResponse
              1 repeated string owned_church_ids
              2 repeated string last_admin_church_ids
              3 bool erasure_withheld
            message ecclesiaflow.church.CanModerateGroupContentRequest
              1 string keycloak_user_id
              2 string church_id
              3 string church_group_id
            message ecclesiaflow.church.CanModerateGroupContentResponse
              1 bool allowed
            message ecclesiaflow.church.CheckBillingRightRequest
              1 string keycloak_user_id
              2 string church_id
            message ecclesiaflow.church.CheckBillingRightResponse
              1 bool allowed
            message ecclesiaflow.church.GetBillingProfileRequest
              1 string church_id
            message ecclesiaflow.church.GetBillingProfileResponse
              1 int64 active_people
              2 string currency
              3 string time_zone
              4 string country
              5 string region
              6 string name
              7 string address_line
              8 string city
              9 string postal_code
            message ecclesiaflow.church.GetMemberLeadersRequest
              1 string keycloak_user_id
            message ecclesiaflow.church.GetMemberLeadersResponse
              1 repeated ecclesiaflow.church.MemberChurchLeaders churches
            message ecclesiaflow.church.MemberChurchLeaders
              1 string church_id
              2 string owner_user_id
              3 repeated string admin_user_ids
            message ecclesiaflow.church.ListMemberGroupsRequest
              1 string church_id
              2 string user_id
            message ecclesiaflow.church.ListMemberGroupsResponse
              1 repeated string group_ids
            enum ecclesiaflow.church.ActivationStatus
              0 ACTIVATION_STATUS_UNSPECIFIED
              1 ACTIVATED
              2 ALREADY_ACTIVE
              3 NOT_FOUND
            file ecclesiaflow/members/members_service.proto package ecclesiaflow.members java_package com.ecclesiaflow.grpc.members
            service ecclesiaflow.members.MembersService
              GetMemberConfirmationStatus ecclesiaflow.members.ConfirmationStatusRequest -> ecclesiaflow.members.ConfirmationStatusResponse
              NotifyAccountActivated ecclesiaflow.members.AccountActivatedRequest -> ecclesiaflow.members.AccountActivatedResponse
              NotifyLocalCredentialsAdded ecclesiaflow.members.LocalCredentialsAddedRequest -> ecclesiaflow.members.LocalCredentialsAddedResponse
              GetMemberProfile ecclesiaflow.members.GetMemberProfileRequest -> ecclesiaflow.members.GetMemberProfileResponse
              GetMemberContacts ecclesiaflow.members.GetMemberContactsRequest -> ecclesiaflow.members.GetMemberContactsResponse
              ProvisionMember ecclesiaflow.members.ProvisionMemberRequest -> ecclesiaflow.members.ProvisionMemberResponse
              GetDonorIdentities ecclesiaflow.members.GetDonorIdentitiesRequest -> ecclesiaflow.members.GetDonorIdentitiesResponse
              GetFinanceLetterContact ecclesiaflow.members.GetFinanceLetterContactRequest -> ecclesiaflow.members.GetFinanceLetterContactResponse
            message ecclesiaflow.members.ConfirmationStatusRequest
              1 string email
            message ecclesiaflow.members.ConfirmationStatusResponse
              1 bool member_exists
              2 bool is_confirmed
            message ecclesiaflow.members.AccountActivatedRequest
              1 string member_id
              2 string keycloak_user_id
            message ecclesiaflow.members.AccountActivatedResponse
              1 bool success
              2 string message
            message ecclesiaflow.members.LocalCredentialsAddedRequest
              1 string keycloak_user_id
            message ecclesiaflow.members.LocalCredentialsAddedResponse
              1 bool success
              2 string message
            message ecclesiaflow.members.GetMemberProfileRequest
              1 string keycloak_user_id
              2 string caller_church_id
            message ecclesiaflow.members.GetMemberProfileResponse
              1 bool found
              2 string first_name
              3 string last_name
              4 string email
              5 string baptism_date
              6 string baptism_type
              7 string baptism_type_label
              8 bool phone_shared_with_church
              9 ecclesiaflow.members.BaptismDeclaration baptism_declared
              10 string email_locale
            message ecclesiaflow.members.GetMemberContactsRequest
              1 repeated string keycloak_user_ids
              2 string caller_church_id
            message ecclesiaflow.members.GetMemberContactsResponse
              1 repeated ecclesiaflow.members.MemberContact contacts
            message ecclesiaflow.members.MemberContact
              1 string keycloak_user_id
              2 string phone_number
              3 optional int64 phone_since_epoch_ms
              4 optional int64 email_since_epoch_ms
            message ecclesiaflow.members.ProvisionMemberRequest
              1 string keycloak_user_id
              2 string email
              3 string first_name
              4 string last_name
              5 string church_id
              6 string address
              7 string phone_number
            message ecclesiaflow.members.ProvisionMemberResponse
              1 string member_id
              2 bool created
            message ecclesiaflow.members.GetDonorIdentitiesRequest
              1 repeated string keycloak_user_ids
              2 string caller_church_id
              3 string purpose
            message ecclesiaflow.members.GetDonorIdentitiesResponse
              1 repeated ecclesiaflow.members.DonorIdentity identities
            message ecclesiaflow.members.DonorIdentity
              1 string keycloak_user_id
              2 string status
              3 string first_name
              4 string middle_initial
              5 string last_name
              6 ecclesiaflow.members.PostalAddress address
              7 string legacy_address
            message ecclesiaflow.members.PostalAddress
              1 string line1
              2 string line2
              3 string city
              4 string region
              5 string postal_code
              6 string country_code
            message ecclesiaflow.members.GetFinanceLetterContactRequest
              1 string keycloak_user_id
              2 string caller_church_id
            message ecclesiaflow.members.GetFinanceLetterContactResponse
              1 string status
              2 string email
              3 string email_locale
            enum ecclesiaflow.members.BaptismDeclaration
              0 BAPTISM_DECLARATION_UNSPECIFIED
              1 BAPTISM_DECLARATION_NOT_BAPTISED
              2 BAPTISM_DECLARATION_BAPTISED
            file ecclesiaflow/email/email_service.proto package ecclesiaflow.email java_package com.ecclesiaflow.grpc.email
            service ecclesiaflow.email.EmailService
              SendEmail ecclesiaflow.email.SendEmailRequest -> ecclesiaflow.email.SendEmailResponse
              GetEmailStatus ecclesiaflow.email.EmailStatusRequest -> ecclesiaflow.email.EmailStatusResponse
              SendBulkEmails ecclesiaflow.email.SendBulkEmailsRequest -> ecclesiaflow.email.SendBulkEmailsResponse
            message ecclesiaflow.email.SendEmailRequest
              1 repeated string to
              2 optional string from
              3 string subject
              4 ecclesiaflow.email.EmailTemplateType template_type
              5 map<string,string> variables
              6 ecclesiaflow.email.Priority priority
              7 optional string locale
              8 optional string reply_to
              9 optional string idempotency_key
              10 optional string church_id
            message ecclesiaflow.email.SendEmailResponse
              1 string email_id
              2 ecclesiaflow.email.Status status
              3 int64 queued_at
              4 optional string message
            message ecclesiaflow.email.EmailStatusRequest
              1 string email_id
            message ecclesiaflow.email.EmailStatusResponse
              1 string email_id
              2 repeated string to
              3 string subject
              4 ecclesiaflow.email.Status status
              5 optional string provider
              6 int64 queued_at
              7 optional int64 sent_at
              8 optional int64 delivered_at
              9 optional int64 failed_at
              10 optional int64 opened_at
              11 int32 clicks
              12 optional string error_message
            message ecclesiaflow.email.SendBulkEmailsRequest
              1 repeated ecclesiaflow.email.SendEmailRequest emails
            message ecclesiaflow.email.SendBulkEmailsResponse
              1 repeated ecclesiaflow.email.SendEmailResponse results
              2 int32 total
              3 int32 queued
              4 int32 failed
            message ecclesiaflow.email.EmailQueueMessage
              1 string email_id
              2 optional string from
              3 repeated string to
              4 string subject
              5 string template_name
              6 map<string,string> variables
              7 ecclesiaflow.email.Priority priority
              8 int32 retry_count
            enum ecclesiaflow.email.EmailTemplateType
              0 EMAIL_TEMPLATE_UNSPECIFIED
              3 EMAIL_TEMPLATE_WELCOME
              4 EMAIL_TEMPLATE_EMAIL_CONFIRMATION
              5 EMAIL_TEMPLATE_PROFILE_UPDATED
              6 EMAIL_TEMPLATE_EMAIL_CHANGE_VERIFICATION
              7 EMAIL_TEMPLATE_CHURCH_SIGNUP_SETUP
              8 EMAIL_TEMPLATE_CHURCH_INVITATION
              9 EMAIL_TEMPLATE_SUSPENSION_NOTICE
              10 EMAIL_TEMPLATE_SENSITIVE_ACTION_CONFIRMATION
              11 EMAIL_TEMPLATE_ACCOUNT_DELETION_REQUESTED
              12 EMAIL_TEMPLATE_ACCOUNT_DELETED
              13 EMAIL_TEMPLATE_RECEIPT_AVAILABLE
              14 EMAIL_TEMPLATE_RECEIPT_REPLACED
              15 EMAIL_TEMPLATE_APP_SIGNUP_CODE
              16 EMAIL_TEMPLATE_SENSITIVE_ACTION_CODE
              17 EMAIL_TEMPLATE_CHURCH_CONTACT_EMAIL_CONFIRMATION
              18 EMAIL_TEMPLATE_EMAIL_CHANGED_NOTICE
              19 EMAIL_TEMPLATE_SUSPENSION_LIFTED
              20 EMAIL_TEMPLATE_CHURCH_SUSPENDED
              21 EMAIL_TEMPLATE_CHURCH_SUSPENSION_LIFTED
              22 EMAIL_TEMPLATE_TWO_FACTOR_RESET_REQUESTED
              23 EMAIL_TEMPLATE_GIFT_RESUME_LINK
              24 EMAIL_TEMPLATE_GIFT_CONFIRMATION
              25 EMAIL_TEMPLATE_RECURRING_GIFT_FAILED
              26 EMAIL_TEMPLATE_GIFT_AUTHENTICATION_REQUIRED
              27 EMAIL_TEMPLATE_GIFT_DISPUTE_OPENED
              28 EMAIL_TEMPLATE_RECURRING_GIFT_CONTINUES
              29 EMAIL_TEMPLATE_PLATFORM_ROLE_GRANTED
              30 EMAIL_TEMPLATE_PLATFORM_ROLE_REVOKED
              31 EMAIL_TEMPLATE_PLATFORM_TEAM_ROLE_GRANTED
              32 EMAIL_TEMPLATE_PLATFORM_TEAM_ROLE_REVOKED
              33 EMAIL_TEMPLATE_EMAIL_CHANGE_REQUESTED
              34 EMAIL_TEMPLATE_PLATFORM_TEAM_CHANGE_PENDING
              35 EMAIL_TEMPLATE_PLATFORM_EVERYDAY_ACCOUNT_SET
              36 EMAIL_TEMPLATE_EVENT_PAYMENT_RECEIPT
              37 EMAIL_TEMPLATE_CHURCH_CLOSING_MEMBER
              38 EMAIL_TEMPLATE_CHURCH_CLOSING_LEADERS
              39 EMAIL_TEMPLATE_CHURCH_CLOSING_REMINDER
              40 EMAIL_TEMPLATE_CHURCH_REOPENED
              41 EMAIL_TEMPLATE_CHURCH_CLOSED
              42 EMAIL_TEMPLATE_CHURCH_ACCESS_CHANGED
              43 EMAIL_TEMPLATE_PAYOUT_DESTINATION_CHANGED
              44 EMAIL_TEMPLATE_PAYOUT_CHANGE_CONTESTED
              45 EMAIL_TEMPLATE_PAYOUT_CHANGE_SETTLED
              reserved 1
              reserved 2
            enum ecclesiaflow.email.Priority
              0 PRIORITY_UNSPECIFIED
              1 PRIORITY_HIGH
              2 PRIORITY_NORMAL
              3 PRIORITY_LOW
            enum ecclesiaflow.email.Status
              0 STATUS_UNSPECIFIED
              1 STATUS_QUEUED
              2 STATUS_SENT
              3 STATUS_DELIVERED
              4 STATUS_FAILED
              5 STATUS_BOUNCED
            file ecclesiaflow/events/event_options.proto package ecclesiaflow.events java_package com.ecclesiaflow.grpc.events
            extend google.protobuf.MessageOptions 50001 repeated string routing_keys
            file ecclesiaflow/events/auth/v1/domain_events.proto package ecclesiaflow.events.auth.v1 java_package com.ecclesiaflow.grpc.events.auth
            message ecclesiaflow.events.auth.v1.SetupTokenIssuedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string email
              4 string raw_token
              5 string flow_id
              6 string display_context_json
              7 int32 expires_in_seconds
              8 bytes sealed_raw_token
              9 string sealed_key_id
              10 string locale
            message ecclesiaflow.events.auth.v1.ExistingAccountNoticeEvent
              1 string email
              2 string locale
              3 string event_id
            message ecclesiaflow.events.auth.v1.TwoFactorRemovedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string email
              4 string locale
              5 ecclesiaflow.events.auth.v1.TwoFactorRemovedEvent.Removal removal
            enum ecclesiaflow.events.auth.v1.TwoFactorRemovedEvent.Removal
              0 REMOVAL_UNSPECIFIED
              1 REMOVAL_ALL
              2 REMOVAL_DEVICE
            message ecclesiaflow.events.auth.v1.AccountSessionsRevokedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string keycloak_user_id
              4 string reason
              5 int64 revoked_at_epoch_ms
            file ecclesiaflow/events/church/v1/church_events.proto package ecclesiaflow.events.church.v1 java_package com.ecclesiaflow.grpc.events.church
            message ecclesiaflow.events.church.v1.ChurchInvitationCreatedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string recipient_email
              4 string invitation_token
              5 string church_id
              6 string church_name
              7 int32 expires_in_seconds
              8 string locale
            message ecclesiaflow.events.church.v1.MemberRemovedFromChurchEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
              4 string member_user_id
              5 string member_display_name
            message ecclesiaflow.events.church.v1.MemberAdmittedToChurchEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
              4 string member_user_id
              5 string member_display_name
            message ecclesiaflow.events.church.v1.MemberAddedToGroupEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
              4 string group_id
              5 string member_user_id
              6 string member_display_name
            message ecclesiaflow.events.church.v1.MemberRemovedFromGroupEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
              4 string group_id
              5 string member_user_id
              6 string member_display_name
            message ecclesiaflow.events.church.v1.NotificationCreatedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
              4 string type
              5 ecclesiaflow.events.church.v1.NotificationCreatedEvent.Target target
              6 repeated ecclesiaflow.events.church.v1.NotificationCreatedEvent.Recipient recipients
            message ecclesiaflow.events.church.v1.NotificationCreatedEvent.Target
              1 string kind
              2 string id
            message ecclesiaflow.events.church.v1.NotificationCreatedEvent.Recipient
              1 string keycloak_user_id
              2 string notification_id
            message ecclesiaflow.events.church.v1.ChurchOwnershipTransferredEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
              4 string previous_owner_user_id
              5 string new_owner_user_id
            message ecclesiaflow.events.church.v1.ChurchActivatedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
            message ecclesiaflow.events.church.v1.MemberCapabilitiesChangedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
              4 string member_user_id
              5 repeated string capabilities
            message ecclesiaflow.events.church.v1.ChurchPublicIdentityChangedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
              4 string name
              5 string street_address
              6 string city
              7 string postal_code
              8 string country_code
              9 string contact_email
              10 string locale
            message ecclesiaflow.events.church.v1.ChurchAppointmentSettingsChangedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
              4 bool sms_allowed
            message ecclesiaflow.events.church.v1.AnnouncementsRemovedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
              4 repeated string announcement_ids
            file ecclesiaflow/events/members/v1/members_events.proto package ecclesiaflow.events.members.v1 java_package com.ecclesiaflow.grpc.events.members
            message ecclesiaflow.events.members.v1.MemberProfileChangedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string keycloak_user_id
              4 string first_name
              5 string last_name
              6 string email
              7 string baptism_date
              8 string baptism_type
              9 string baptism_type_label
              10 bool phone_shared_with_church
              11 ecclesiaflow.events.members.v1.BaptismDeclaration baptism_declared
            message ecclesiaflow.events.members.v1.MemberAnonymizedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string keycloak_user_id
            message ecclesiaflow.events.members.v1.MemberContactsErasedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string keycloak_user_id
              4 repeated string recipient_digests
            message ecclesiaflow.events.members.v1.MemberDeactivatedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string keycloak_user_id
              4 repeated string recipient_digests
            message ecclesiaflow.events.members.v1.MemberReactivatedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string keycloak_user_id
              4 repeated string recipient_digests
            message ecclesiaflow.events.members.v1.MemberSuspendedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string keycloak_user_id
              4 string reason_code
            message ecclesiaflow.events.members.v1.MemberSuspensionLiftedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string keycloak_user_id
              4 string reason_code
            enum ecclesiaflow.events.members.v1.BaptismDeclaration
              0 BAPTISM_DECLARATION_UNSPECIFIED
              1 BAPTISM_DECLARATION_NOT_BAPTISED
              2 BAPTISM_DECLARATION_BAPTISED
            file ecclesiaflow/events/chat/v1/chat_events.proto package ecclesiaflow.events.chat.v1 java_package com.ecclesiaflow.grpc.events.chat
            message ecclesiaflow.events.chat.v1.ChatMessagePostedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
              4 string conversation_id
              5 string message_id
              6 string sender_user_id
              7 string conversation_kind
              8 bool is_request
              9 repeated string recipient_user_ids
            file ecclesiaflow/events/moderation/v1/moderation_events.proto package ecclesiaflow.events.moderation.v1 java_package com.ecclesiaflow.grpc.events.moderation
            message ecclesiaflow.events.moderation.v1.ContentReportedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string report_id
              4 string content_kind
              5 string content_id
              6 string container_kind
              7 string container_id
              8 string church_id
              9 string reporter_user_id
              10 string author_user_id
              11 string reason
            message ecclesiaflow.events.moderation.v1.ModerationActionTakenEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string report_id
              4 string action
              5 string actor_user_id
              6 string subject_user_id
            file ecclesiaflow/billing/billing_credit_service.proto package ecclesiaflow.billing java_package com.ecclesiaflow.grpc.billing
            service ecclesiaflow.billing.BillingCreditService
              ReserveCredits ecclesiaflow.billing.ReserveCreditsRequest -> ecclesiaflow.billing.ReserveCreditsResponse
              CommitCredits ecclesiaflow.billing.CommitCreditsRequest -> ecclesiaflow.billing.CommitCreditsResponse
              ReleaseCredits ecclesiaflow.billing.ReleaseCreditsRequest -> ecclesiaflow.billing.ReleaseCreditsResponse
              GetCreditBalance ecclesiaflow.billing.GetCreditBalanceRequest -> ecclesiaflow.billing.GetCreditBalanceResponse
            message ecclesiaflow.billing.ReserveCreditsRequest
              1 string church_id
              2 ecclesiaflow.billing.CreditChannel channel
              3 string reference
              4 int64 units
            message ecclesiaflow.billing.ReserveCreditsResponse
              1 bool granted
              2 int64 expires_at_epoch_ms
            message ecclesiaflow.billing.CommitCreditsRequest
              1 string church_id
              2 string reference
              3 int64 units_sent
            message ecclesiaflow.billing.CommitCreditsResponse
              1 int64 committed_units
              2 int64 held_units
            message ecclesiaflow.billing.ReleaseCreditsRequest
              1 string church_id
              2 string reference
              3 string release_reference
              4 int64 units
            message ecclesiaflow.billing.ReleaseCreditsResponse
              1 int64 released_units
              2 int64 held_units
            message ecclesiaflow.billing.GetCreditBalanceRequest
              1 string church_id
              2 ecclesiaflow.billing.CreditChannel channel
            message ecclesiaflow.billing.GetCreditBalanceResponse
              1 int64 available_units
              2 int64 held_units
            enum ecclesiaflow.billing.CreditChannel
              0 CREDIT_CHANNEL_UNSPECIFIED
              1 CREDIT_CHANNEL_SMS_SEGMENT
              2 CREDIT_CHANNEL_EMAIL
            file ecclesiaflow/events/billing/v1/billing_events.proto package ecclesiaflow.events.billing.v1 java_package com.ecclesiaflow.grpc.events.billing
            message ecclesiaflow.events.billing.v1.ChurchEntitlementChangedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
              4 int64 version
              5 string access_status
              6 string plan_code
              7 optional int64 people_limit
              8 int64 email_monthly_quota
              9 int32 email_margin_permille
              10 bool sms_open
              11 optional int64 valid_until_epoch_ms
              12 string restriction_reason
              13 bool modules_sold
              14 repeated string modules
            message ecclesiaflow.events.billing.v1.BillingNoticeEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
              4 string kind
              5 map<string,string> params
            file ecclesiaflow/billing/billing_entitlement_service.proto package ecclesiaflow.billing java_package com.ecclesiaflow.grpc.billing
            service ecclesiaflow.billing.BillingEntitlementService
              GetEntitlement ecclesiaflow.billing.GetEntitlementRequest -> ecclesiaflow.billing.GetEntitlementResponse
            message ecclesiaflow.billing.GetEntitlementRequest
              1 string church_id
            message ecclesiaflow.billing.GetEntitlementResponse
              1 string church_id
              2 int64 version
              3 string access_status
              4 string plan_code
              5 optional int64 people_limit
              6 int64 email_monthly_quota
              7 int32 email_margin_permille
              8 bool sms_open
              9 optional int64 valid_until_epoch_ms
              10 string restriction_reason
              11 bool modules_sold
              12 repeated string modules
            file ecclesiaflow/events/appointments/v1/appointments_events.proto package ecclesiaflow.events.appointments.v1 java_package com.ecclesiaflow.grpc.events.appointments
            message ecclesiaflow.events.appointments.v1.AppointmentBookedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string space_id
              4 string booking_id
              5 string origin_booking_id
              6 int32 sequence
              7 string calendar_id
              8 string type_id
              9 string host_subject
              10 string booker_subject
              11 int64 starts_at_epoch_ms
              12 int64 ends_at_epoch_ms
              13 string host_time_zone
              14 string booker_time_zone
              15 string type_title
              16 string host_display_name
              17 string booker_display_name
              18 string location_kind
              19 string location_place
              20 string location_link
              21 string status
              30 string booker_kind
              31 string booked_by_subject
              32 string actor_subject
              33 repeated string notice_channels
              34 repeated string delegate_subjects
              35 bool has_host_message
            message ecclesiaflow.events.appointments.v1.AppointmentConfirmedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string space_id
              4 string booking_id
              5 string origin_booking_id
              6 int32 sequence
              7 string calendar_id
              8 string type_id
              9 string host_subject
              10 string booker_subject
              11 int64 starts_at_epoch_ms
              12 int64 ends_at_epoch_ms
              13 string host_time_zone
              14 string booker_time_zone
              15 string type_title
              16 string host_display_name
              17 string booker_display_name
              18 string location_kind
              19 string location_place
              20 string location_link
              21 string status
              30 string booker_kind
              31 string booked_by_subject
              32 string actor_subject
              33 repeated string notice_channels
              34 repeated string delegate_subjects
              35 bool has_host_message
            message ecclesiaflow.events.appointments.v1.AppointmentMovedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string space_id
              4 string booking_id
              5 string origin_booking_id
              6 int32 sequence
              7 string calendar_id
              8 string type_id
              9 string host_subject
              10 string booker_subject
              11 int64 starts_at_epoch_ms
              12 int64 ends_at_epoch_ms
              13 string host_time_zone
              14 string booker_time_zone
              15 string type_title
              16 string host_display_name
              17 string booker_display_name
              18 string location_kind
              19 string location_place
              20 string location_link
              21 string status
              22 string previous_booking_id
              23 int64 previous_starts_at_epoch_ms
              24 int64 previous_ends_at_epoch_ms
              25 string actor
              30 string booker_kind
              31 string booked_by_subject
              32 string actor_subject
              33 repeated string notice_channels
              34 repeated string delegate_subjects
              35 bool has_host_message
            message ecclesiaflow.events.appointments.v1.AppointmentCancelledEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string space_id
              4 string booking_id
              5 string origin_booking_id
              6 int32 sequence
              7 string calendar_id
              8 string type_id
              9 string host_subject
              10 string booker_subject
              11 int64 starts_at_epoch_ms
              12 int64 ends_at_epoch_ms
              13 string host_time_zone
              14 string booker_time_zone
              15 string type_title
              16 string host_display_name
              17 string booker_display_name
              18 string location_kind
              19 string location_place
              20 string location_link
              21 string status
              22 string actor
              23 string reason_code
              30 string booker_kind
              31 string booked_by_subject
              32 string actor_subject
              33 repeated string notice_channels
              34 repeated string delegate_subjects
              35 bool has_host_message
            message ecclesiaflow.events.appointments.v1.AppointmentReminderDueEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string space_id
              4 string booking_id
              5 string origin_booking_id
              6 int32 sequence
              7 string calendar_id
              8 string type_id
              9 string host_subject
              10 string booker_subject
              11 int64 starts_at_epoch_ms
              12 int64 ends_at_epoch_ms
              13 string host_time_zone
              14 string booker_time_zone
              15 string type_title
              16 string host_display_name
              17 string booker_display_name
              18 string location_kind
              19 string location_place
              20 string location_link
              21 string status
              22 string offset
              30 string booker_kind
              31 string booked_by_subject
              32 string actor_subject
              33 repeated string notice_channels
              34 repeated string delegate_subjects
              35 bool has_host_message
            message ecclesiaflow.events.appointments.v1.AppointmentMoveRequestedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string space_id
              4 string booking_id
              5 string origin_booking_id
              6 int32 sequence
              7 string calendar_id
              8 string type_id
              9 string host_subject
              10 string booker_subject
              11 int64 starts_at_epoch_ms
              12 int64 ends_at_epoch_ms
              13 string host_time_zone
              14 string booker_time_zone
              15 string type_title
              16 string host_display_name
              17 string booker_display_name
              18 string location_kind
              19 string location_place
              20 string location_link
              21 string status
              22 int64 move_expires_at_epoch_ms
              30 string booker_kind
              31 string booked_by_subject
              32 string actor_subject
              33 repeated string notice_channels
              34 repeated string delegate_subjects
              35 bool has_host_message
            message ecclesiaflow.events.appointments.v1.CalendarDelegateAddedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string space_id
              4 string calendar_id
              5 string host_subject
              6 string delegate_subject
            message ecclesiaflow.events.appointments.v1.CalendarDelegateRemovedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string space_id
              4 string calendar_id
              5 string host_subject
              6 string delegate_subject
              7 string cause
            file ecclesiaflow/payments/payments_service.proto package ecclesiaflow.payments java_package com.ecclesiaflow.grpc.payments
            service ecclesiaflow.payments.PaymentsService
              OpenMerchantAccount ecclesiaflow.payments.OpenMerchantAccountRequest -> ecclesiaflow.payments.OpenMerchantAccountResponse
              CreateOnboardingSession ecclesiaflow.payments.CreateOnboardingSessionRequest -> ecclesiaflow.payments.CreateOnboardingSessionResponse
              GetMerchantAccount ecclesiaflow.payments.GetMerchantAccountRequest -> ecclesiaflow.payments.GetMerchantAccountResponse
              DisableMerchantAccount ecclesiaflow.payments.DisableMerchantAccountRequest -> ecclesiaflow.payments.DisableMerchantAccountResponse
              StartPayment ecclesiaflow.payments.StartPaymentRequest -> ecclesiaflow.payments.StartPaymentResponse
              ChargeSavedMethod ecclesiaflow.payments.ChargeSavedMethodRequest -> ecclesiaflow.payments.ChargeSavedMethodResponse
              StartMethodSetup ecclesiaflow.payments.StartMethodSetupRequest -> ecclesiaflow.payments.StartMethodSetupResponse
              GetPayment ecclesiaflow.payments.GetPaymentRequest -> ecclesiaflow.payments.GetPaymentResponse
              FindPaymentByReference ecclesiaflow.payments.FindPaymentByReferenceRequest -> ecclesiaflow.payments.FindPaymentByReferenceResponse
              ListPayments ecclesiaflow.payments.ListPaymentsRequest -> ecclesiaflow.payments.ListPaymentsResponse
              RefundPayment ecclesiaflow.payments.RefundPaymentRequest -> ecclesiaflow.payments.RefundPaymentResponse
              ListPayoutLines ecclesiaflow.payments.ListPayoutLinesRequest -> ecclesiaflow.payments.ListPayoutLinesResponse
              GetProviderStatus ecclesiaflow.payments.GetProviderStatusRequest -> ecclesiaflow.payments.GetProviderStatusResponse
              ErasePayer ecclesiaflow.payments.ErasePayerRequest -> ecclesiaflow.payments.ErasePayerResponse
              GetPayoutHold ecclesiaflow.payments.GetPayoutHoldRequest -> ecclesiaflow.payments.GetPayoutHoldResponse
              DecidePayoutHold ecclesiaflow.payments.DecidePayoutHoldRequest -> ecclesiaflow.payments.DecidePayoutHoldResponse
            message ecclesiaflow.payments.MerchantAccount
              1 string merchant_account_id
              2 string merchant_ref
              3 string provider
              4 string provider_account_ref
              5 string country
              6 string currency
              7 string entity_kind
              8 string status
              9 bool charges_enabled
              10 bool payouts_enabled
              11 repeated string requirements_due
              12 string disabled_reason
              13 string provider_status
              14 bool live
              15 int64 version
            message ecclesiaflow.payments.SavedMethod
              1 string saved_method_id
              2 string payer_key
              3 string brand
              4 string last4
              5 int32 exp_month
              6 int32 exp_year
              7 string status
            message ecclesiaflow.payments.Refund
              1 string refund_id
              2 string payment_id
              3 string caller_reference
              4 string origin
              5 int64 amount_minor
              6 string currency
              7 string status
              8 string reason_code
              9 string provider_refund_ref
              10 string provider_status
              11 int64 requested_at_epoch_ms
              12 int64 settled_at_epoch_ms
            message ecclesiaflow.payments.Dispute
              1 string dispute_id
              2 string payment_id
              3 string phase
              4 int64 amount_minor
              5 string currency
              6 int64 respond_by_epoch_ms
              7 string provider_dispute_ref
              8 string provider_status
            message ecclesiaflow.payments.Payment
              1 string payment_id
              2 string merchant_account_id
              3 string merchant_ref
              4 string caller_reference
              5 string kind
              6 int64 amount_minor
              7 string currency
              8 string status
              9 string reason_code
              10 string provider
              11 string provider_status
              12 string provider_failure_code
              13 string provider_payment_ref
              14 string hosted_url
              15 int64 expires_at_epoch_ms
              16 int64 paid_at_epoch_ms
              17 int64 refunded_minor
              18 ecclesiaflow.payments.SavedMethod saved_method
              19 bool live
              20 int64 version
              21 int64 created_at_epoch_ms
              22 int64 updated_at_epoch_ms
              23 repeated ecclesiaflow.payments.Refund refunds
              24 repeated ecclesiaflow.payments.Dispute disputes
              25 string client_secret
              26 string provider_account_ref
              27 string presentation
              28 string method_brand
              29 string method_last4
            message ecclesiaflow.payments.MethodSetup
              1 string method_setup_id
              2 string merchant_account_id
              3 string caller_reference
              4 string payer_key
              5 string status
              6 string reason_code
              7 string hosted_url
              8 int64 expires_at_epoch_ms
              9 ecclesiaflow.payments.SavedMethod saved_method
              10 string provider
              11 string provider_status
              12 string client_secret
              13 string provider_account_ref
              14 string presentation
            message ecclesiaflow.payments.Payout
              1 string payout_id
              2 string merchant_account_id
              3 int64 amount_minor
              4 string currency
              5 string status
              6 int64 arrival_at_epoch_ms
              7 string provider
              8 string provider_payout_ref
              9 string provider_status
              10 string provider_failure_code
            message ecclesiaflow.payments.PayoutLine
              1 string kind
              2 int64 gross_minor
              3 int64 fee_minor
              4 int64 net_minor
              5 string currency
              6 string payment_id
              7 string caller_reference
              8 string refund_id
              9 string dispute_id
            message ecclesiaflow.payments.PayoutHold
              1 string payout_hold_id
              2 string merchant_account_id
              3 string merchant_ref
              4 string status
              5 string release_reason
              6 string destination_kind
              7 string destination_last4
              8 int64 detected_at_epoch_ms
              9 int64 release_due_at_epoch_ms
              10 bool payouts_suspended
              11 bool paid_out
              12 int64 released_at_epoch_ms
              13 int64 version
              14 int64 last_unchanged_at_epoch_ms
            message ecclesiaflow.payments.OpenMerchantAccountRequest
              1 string merchant_ref
              2 string country
              3 string currency
              4 string entity_kind
            message ecclesiaflow.payments.OpenMerchantAccountResponse
              1 ecclesiaflow.payments.MerchantAccount merchant_account
            message ecclesiaflow.payments.CreateOnboardingSessionRequest
              1 string merchant_account_id
              2 repeated string components
              3 repeated string features
            message ecclesiaflow.payments.CreateOnboardingSessionResponse
              1 string provider
              2 string client_secret
              3 int64 expires_at_epoch_ms
            message ecclesiaflow.payments.GetMerchantAccountRequest
              1 string merchant_account_id
            message ecclesiaflow.payments.GetMerchantAccountResponse
              1 ecclesiaflow.payments.MerchantAccount merchant_account
            message ecclesiaflow.payments.DisableMerchantAccountRequest
              1 string merchant_account_id
            message ecclesiaflow.payments.DisableMerchantAccountResponse
              1 ecclesiaflow.payments.MerchantAccount merchant_account
            message ecclesiaflow.payments.StartPaymentRequest
              1 string merchant_account_id
              2 string caller_reference
              3 int64 amount_minor
              4 string currency
              5 string success_url
              6 string cancel_url
              7 string item_label
              8 string purpose
              9 string locale
              10 bool save_method
              11 string payer_key
              12 string payer_email
              13 string presentation
              14 string return_url
            message ecclesiaflow.payments.StartPaymentResponse
              1 ecclesiaflow.payments.Payment payment
            message ecclesiaflow.payments.ChargeSavedMethodRequest
              1 string merchant_account_id
              2 string caller_reference
              3 string saved_method_id
              4 int64 amount_minor
              5 string currency
            message ecclesiaflow.payments.ChargeSavedMethodResponse
              1 ecclesiaflow.payments.Payment payment
            message ecclesiaflow.payments.StartMethodSetupRequest
              1 string merchant_account_id
              2 string caller_reference
              3 string payer_key
              4 string replaces_saved_method_id
              5 string success_url
              6 string cancel_url
              7 string locale
              8 string payer_email
              9 string presentation
              10 string return_url
            message ecclesiaflow.payments.StartMethodSetupResponse
              1 ecclesiaflow.payments.MethodSetup method_setup
            message ecclesiaflow.payments.GetPaymentRequest
              1 string payment_id
            message ecclesiaflow.payments.GetPaymentResponse
              1 ecclesiaflow.payments.Payment payment
            message ecclesiaflow.payments.FindPaymentByReferenceRequest
              1 string caller_reference
            message ecclesiaflow.payments.FindPaymentByReferenceResponse
              1 ecclesiaflow.payments.Payment payment
            message ecclesiaflow.payments.ListPaymentsRequest
              1 string merchant_account_id
              2 int64 changed_from_epoch_ms
              3 int64 changed_to_epoch_ms
              4 int32 limit
              5 string cursor
            message ecclesiaflow.payments.ListPaymentsResponse
              1 repeated ecclesiaflow.payments.Payment payments
              2 string next_cursor
            message ecclesiaflow.payments.RefundPaymentRequest
              1 string payment_id
              2 string caller_reference
              3 int64 amount_minor
              4 string currency
              5 string reason_code
            message ecclesiaflow.payments.RefundPaymentResponse
              1 ecclesiaflow.payments.Refund refund
            message ecclesiaflow.payments.ListPayoutLinesRequest
              1 string merchant_account_id
              2 string payout_id
              3 int32 limit
              4 string cursor
            message ecclesiaflow.payments.ListPayoutLinesResponse
              1 ecclesiaflow.payments.Payout payout
              2 repeated ecclesiaflow.payments.PayoutLine lines
              3 string next_cursor
            message ecclesiaflow.payments.GetProviderStatusRequest
              1 string provider
              2 string merchant_account_id
            message ecclesiaflow.payments.GetProviderStatusResponse
              1 string provider
              2 string status
              3 int64 since_epoch_ms
              4 int64 checked_at_epoch_ms
            message ecclesiaflow.payments.ErasePayerRequest
              1 string payer_key
            message ecclesiaflow.payments.ErasePayerResponse
              1 int32 erased_payers
            message ecclesiaflow.payments.GetPayoutHoldRequest
              1 string payout_hold_id
            message ecclesiaflow.payments.GetPayoutHoldResponse
              1 ecclesiaflow.payments.PayoutHold payout_hold
            message ecclesiaflow.payments.DecidePayoutHoldRequest
              1 string payout_hold_id
              2 string decision
              3 int64 expected_version
            message ecclesiaflow.payments.DecidePayoutHoldResponse
              1 ecclesiaflow.payments.PayoutHold payout_hold
            file ecclesiaflow/events/payments/v1/payments_events.proto package ecclesiaflow.events.payments.v1 java_package com.ecclesiaflow.grpc.events.payments
            message ecclesiaflow.events.payments.v1.MerchantAccountChangedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string merchant_account_id
              4 string merchant_ref
              5 string provider
              6 string provider_account_ref
              7 string country
              8 string currency
              9 string status
              10 string provider_status
              11 bool charges_enabled
              12 bool payouts_enabled
              13 string disabled_reason
              14 int64 version
            message ecclesiaflow.events.payments.v1.PaymentSucceededEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string merchant_account_id
              4 string merchant_ref
              5 string payment_id
              6 string caller_reference
              7 int64 amount_minor
              8 string currency
              9 string provider
              10 string provider_payment_ref
              11 string status
              12 string provider_status
            message ecclesiaflow.events.payments.v1.PaymentFailedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string merchant_account_id
              4 string merchant_ref
              5 string payment_id
              6 string caller_reference
              7 int64 amount_minor
              8 string currency
              9 string provider
              10 string provider_payment_ref
              11 string status
              12 string provider_status
              13 string reason_code
              14 string provider_failure_code
            message ecclesiaflow.events.payments.v1.PaymentRefundedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string merchant_account_id
              4 string merchant_ref
              5 string payment_id
              6 string caller_reference
              7 int64 amount_minor
              8 string currency
              9 string provider
              10 string provider_payment_ref
              11 string status
              12 string provider_status
              13 string refund_id
              14 string refund_caller_reference
              15 string refund_origin
              16 int64 refund_amount_minor
              17 string provider_refund_ref
              18 string refund_status
              19 string refund_provider_status
            message ecclesiaflow.events.payments.v1.PaymentDisputedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string merchant_account_id
              4 string merchant_ref
              5 string payment_id
              6 string caller_reference
              7 int64 amount_minor
              8 string currency
              9 string provider
              10 string provider_payment_ref
              11 string status
              12 string provider_status
              13 string dispute_id
              14 string phase
              15 int64 dispute_amount_minor
              16 int64 respond_by_epoch_ms
              17 string provider_dispute_ref
              18 string dispute_provider_status
            message ecclesiaflow.events.payments.v1.PayoutChangedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string merchant_account_id
              4 string merchant_ref
              5 string payout_id
              6 int64 amount_minor
              7 string currency
              8 string provider
              9 string provider_payout_ref
              10 string status
              11 string provider_status
              12 int64 arrival_at_epoch_ms
              13 string provider_failure_code
            message ecclesiaflow.events.payments.v1.ProviderStatusChangedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string provider
              4 string status
              5 string previous_status
            message ecclesiaflow.events.payments.v1.PayoutHoldChangedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string merchant_account_id
              4 string merchant_ref
              5 string payout_hold_id
              6 string status
              7 string release_reason
              8 bool payouts_suspended
              9 int64 release_due_at_epoch_ms
              10 int64 version
            file ecclesiaflow/appointments/appointments_notice_service.proto package ecclesiaflow.appointments java_package com.ecclesiaflow.grpc.appointments
            service ecclesiaflow.appointments.AppointmentsNoticeService
              GetNoticeDetails ecclesiaflow.appointments.GetNoticeDetailsRequest -> ecclesiaflow.appointments.GetNoticeDetailsResponse
            message ecclesiaflow.appointments.GetNoticeDetailsRequest
              1 string space_id
              2 string booking_id
            message ecclesiaflow.appointments.GetNoticeDetailsResponse
              1 bool found
              2 string guest_name
              3 string guest_phone
              4 string guest_email
              5 string guest_locale
              6 string host_message
            file ecclesiaflow/appointments/appointments_admin_service.proto package ecclesiaflow.appointments java_package com.ecclesiaflow.grpc.appointments
            service ecclesiaflow.appointments.AppointmentsAdminService
              SetSpaceChannels ecclesiaflow.appointments.SetSpaceChannelsRequest -> ecclesiaflow.appointments.SetSpaceChannelsResponse
            message ecclesiaflow.appointments.SetSpaceChannelsRequest
              1 string space_id
              2 repeated string allowed_channels
            message ecclesiaflow.appointments.SetSpaceChannelsResponse
            file ecclesiaflow/events/church/v1/church_suspension_events.proto package ecclesiaflow.events.church.v1 java_package com.ecclesiaflow.grpc.events.church
            message ecclesiaflow.events.church.v1.ChurchSuspendedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
              4 string reason_code
            message ecclesiaflow.events.church.v1.ChurchSuspensionLiftedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
              4 string reason_code
            file ecclesiaflow/events/church/v1/church_closure_events.proto package ecclesiaflow.events.church.v1 java_package com.ecclesiaflow.grpc.events.church
            message ecclesiaflow.events.church.v1.ChurchClosureRequestedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
              4 string reason_code
              5 int64 due_at_epoch_ms
            message ecclesiaflow.events.church.v1.ChurchClosureCancelledEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
              4 string reason_code
            message ecclesiaflow.events.church.v1.ChurchClosedEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
              4 string reason_code
            message ecclesiaflow.events.church.v1.ChurchClosedMemberNamesEvent
              1 string event_id
              2 int64 occurred_at_epoch_ms
              3 string church_id
              4 repeated ecclesiaflow.events.church.v1.ChurchClosedMemberNamesEvent.MemberName names
            message ecclesiaflow.events.church.v1.ChurchClosedMemberNamesEvent.MemberName
              1 string member_user_id
              2 string member_display_name
            file ecclesiaflow/bible/bible_passage_service.proto package ecclesiaflow.bible java_package com.ecclesiaflow.grpc.bible
            service ecclesiaflow.bible.BiblePassageService
              ResolvePassage ecclesiaflow.bible.ResolvePassageRequest -> ecclesiaflow.bible.ResolvePassageResponse
            message ecclesiaflow.bible.ResolvePassageRequest
              1 ecclesiaflow.bible.VersionPassage passage
              2 ecclesiaflow.bible.WrittenReference written
              3 repeated string languages
            message ecclesiaflow.bible.VersionPassage
              1 string version_code
              2 string passage
            message ecclesiaflow.bible.WrittenReference
              1 string text
              2 string language
            message ecclesiaflow.bible.ResolvePassageResponse
              1 bool found
              2 string address
              3 repeated ecclesiaflow.bible.PassageText texts
            message ecclesiaflow.bible.PassageText
              1 string language
              2 string version_code
              3 string version_name
              4 string passage
              5 string reference
              6 string text
              7 string rights_notice
            file ecclesiaflow/bible/bible_meaning_service.proto package ecclesiaflow.bible java_package com.ecclesiaflow.grpc.bible
            service ecclesiaflow.bible.BibleMeaningService
              Embed ecclesiaflow.bible.EmbedRequest -> ecclesiaflow.bible.EmbedResponse
            message ecclesiaflow.bible.EmbedRequest
              1 repeated string texts
              2 string purpose
            message ecclesiaflow.bible.EmbedResponse
              1 string model
              2 repeated bytes vectors
            """;

    private static final String ROUTES = """
            auth.setup-token.issued.v1 ecclesiaflow.events.auth.v1.SetupTokenIssuedEvent
            auth.existing-account.notice.v1 ecclesiaflow.events.auth.v1.ExistingAccountNoticeEvent
            auth.two-factor.removed.v1 ecclesiaflow.events.auth.v1.TwoFactorRemovedEvent
            auth.account.sessions-revoked.v1 ecclesiaflow.events.auth.v1.AccountSessionsRevokedEvent
            church.invitation.created.v1 ecclesiaflow.events.church.v1.ChurchInvitationCreatedEvent
            church.member.removed-from-church.v1 ecclesiaflow.events.church.v1.MemberRemovedFromChurchEvent
            church.member.admitted-to-church.v1 ecclesiaflow.events.church.v1.MemberAdmittedToChurchEvent
            church.member.added-to-group.v1 ecclesiaflow.events.church.v1.MemberAddedToGroupEvent
            church.member.removed-from-group.v1 ecclesiaflow.events.church.v1.MemberRemovedFromGroupEvent
            church.notification.created.v1 ecclesiaflow.events.church.v1.NotificationCreatedEvent
            church.ownership.transferred.v1 ecclesiaflow.events.church.v1.ChurchOwnershipTransferredEvent
            church.church.activated.v1 ecclesiaflow.events.church.v1.ChurchActivatedEvent
            church.member.capabilities-changed.v1 ecclesiaflow.events.church.v1.MemberCapabilitiesChangedEvent
            church.public-identity.changed.v1 ecclesiaflow.events.church.v1.ChurchPublicIdentityChangedEvent
            church.appointments.settings-changed.v1 ecclesiaflow.events.church.v1.ChurchAppointmentSettingsChangedEvent
            church.announcement.removed.v1 ecclesiaflow.events.church.v1.AnnouncementsRemovedEvent
            members.profile.changed ecclesiaflow.events.members.v1.MemberProfileChangedEvent
            members.profile.anonymized ecclesiaflow.events.members.v1.MemberAnonymizedEvent
            members.contacts.erased ecclesiaflow.events.members.v1.MemberContactsErasedEvent
            members.account.deactivated ecclesiaflow.events.members.v1.MemberDeactivatedEvent
            members.account.reactivated ecclesiaflow.events.members.v1.MemberReactivatedEvent
            members.account.suspended.v1 ecclesiaflow.events.members.v1.MemberSuspendedEvent
            members.account.suspension-lifted.v1 ecclesiaflow.events.members.v1.MemberSuspensionLiftedEvent
            chat.message.posted.v1 ecclesiaflow.events.chat.v1.ChatMessagePostedEvent
            chat.content.reported.v1 ecclesiaflow.events.moderation.v1.ContentReportedEvent
            church.content.reported.v1 ecclesiaflow.events.moderation.v1.ContentReportedEvent
            chat.moderation.action-taken.v1 ecclesiaflow.events.moderation.v1.ModerationActionTakenEvent
            church.moderation.action-taken.v1 ecclesiaflow.events.moderation.v1.ModerationActionTakenEvent
            members.moderation.action-taken.v1 ecclesiaflow.events.moderation.v1.ModerationActionTakenEvent
            billing.entitlement.changed.v1 ecclesiaflow.events.billing.v1.ChurchEntitlementChangedEvent
            billing.notice.raised.v1 ecclesiaflow.events.billing.v1.BillingNoticeEvent
            appointments.booking.booked.v1 ecclesiaflow.events.appointments.v1.AppointmentBookedEvent
            appointments.booking.confirmed.v1 ecclesiaflow.events.appointments.v1.AppointmentConfirmedEvent
            appointments.booking.moved.v1 ecclesiaflow.events.appointments.v1.AppointmentMovedEvent
            appointments.booking.cancelled.v1 ecclesiaflow.events.appointments.v1.AppointmentCancelledEvent
            appointments.booking.reminder-due.v1 ecclesiaflow.events.appointments.v1.AppointmentReminderDueEvent
            appointments.booking.move-requested.v1 ecclesiaflow.events.appointments.v1.AppointmentMoveRequestedEvent
            appointments.calendar.delegate-added.v1 ecclesiaflow.events.appointments.v1.CalendarDelegateAddedEvent
            appointments.calendar.delegate-removed.v1 ecclesiaflow.events.appointments.v1.CalendarDelegateRemovedEvent
            payments.merchant-account.changed.v1 ecclesiaflow.events.payments.v1.MerchantAccountChangedEvent
            payments.payment.succeeded.v1 ecclesiaflow.events.payments.v1.PaymentSucceededEvent
            payments.payment.failed.v1 ecclesiaflow.events.payments.v1.PaymentFailedEvent
            payments.payment.refunded.v1 ecclesiaflow.events.payments.v1.PaymentRefundedEvent
            payments.payment.disputed.v1 ecclesiaflow.events.payments.v1.PaymentDisputedEvent
            payments.payout.changed.v1 ecclesiaflow.events.payments.v1.PayoutChangedEvent
            payments.provider.status-changed.v1 ecclesiaflow.events.payments.v1.ProviderStatusChangedEvent
            payments.payout-hold.changed.v1 ecclesiaflow.events.payments.v1.PayoutHoldChangedEvent
            church.church.suspended.v1 ecclesiaflow.events.church.v1.ChurchSuspendedEvent
            church.church.suspension-lifted.v1 ecclesiaflow.events.church.v1.ChurchSuspensionLiftedEvent
            church.church.closure-requested.v1 ecclesiaflow.events.church.v1.ChurchClosureRequestedEvent
            church.church.closure-cancelled.v1 ecclesiaflow.events.church.v1.ChurchClosureCancelledEvent
            church.church.closed.v1 ecclesiaflow.events.church.v1.ChurchClosedEvent
            church.church.closed-member-names.v1 ecclesiaflow.events.church.v1.ChurchClosedMemberNamesEvent
            """;
}
