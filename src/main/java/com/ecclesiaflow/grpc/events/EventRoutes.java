package com.ecclesiaflow.grpc.events;

/**
 * The exact routing keys the event messages declare in {@code (ecclesiaflow.events.routing_keys)}.
 * Publishers and bindings name these constants, never a literal or a wildcard: a copied key drifts
 * from its producer, and ContractWireCompatibilityTest holds this class equal to the declarations.
 */
public final class EventRoutes {

    public static final String AUTH_SETUP_TOKEN_ISSUED_V1 = "auth.setup-token.issued.v1";
    public static final String AUTH_EXISTING_ACCOUNT_NOTICE_V1 = "auth.existing-account.notice.v1";
    public static final String AUTH_TWO_FACTOR_REMOVED_V1 = "auth.two-factor.removed.v1";
    public static final String AUTH_ACCOUNT_SESSIONS_REVOKED_V1 = "auth.account.sessions-revoked.v1";

    public static final String CHURCH_INVITATION_CREATED_V1 = "church.invitation.created.v1";
    public static final String CHURCH_MEMBER_REMOVED_FROM_CHURCH_V1 = "church.member.removed-from-church.v1";
    public static final String CHURCH_MEMBER_ADMITTED_TO_CHURCH_V1 = "church.member.admitted-to-church.v1";
    public static final String CHURCH_MEMBER_ADDED_TO_GROUP_V1 = "church.member.added-to-group.v1";
    public static final String CHURCH_MEMBER_REMOVED_FROM_GROUP_V1 = "church.member.removed-from-group.v1";
    public static final String CHURCH_NOTIFICATION_CREATED_V1 = "church.notification.created.v1";
    public static final String CHURCH_OWNERSHIP_TRANSFERRED_V1 = "church.ownership.transferred.v1";
    public static final String CHURCH_CHURCH_ACTIVATED_V1 = "church.church.activated.v1";
    public static final String CHURCH_MEMBER_CAPABILITIES_CHANGED_V1 = "church.member.capabilities-changed.v1";
    public static final String CHURCH_PUBLIC_IDENTITY_CHANGED_V1 = "church.public-identity.changed.v1";
    public static final String CHURCH_APPOINTMENTS_SETTINGS_CHANGED_V1 = "church.appointments.settings-changed.v1";
    public static final String CHURCH_ANNOUNCEMENT_REMOVED_V1 = "church.announcement.removed.v1";

    // Published before the .v1 suffix rule; a key never changes, so these stay as they are.
    public static final String MEMBERS_PROFILE_CHANGED = "members.profile.changed";
    public static final String MEMBERS_PROFILE_ANONYMIZED = "members.profile.anonymized";
    public static final String MEMBERS_CONTACTS_ERASED = "members.contacts.erased";
    public static final String MEMBERS_ACCOUNT_DEACTIVATED = "members.account.deactivated";
    public static final String MEMBERS_ACCOUNT_REACTIVATED = "members.account.reactivated";

    public static final String MEMBERS_ACCOUNT_SUSPENDED_V1 = "members.account.suspended.v1";
    public static final String MEMBERS_ACCOUNT_SUSPENSION_LIFTED_V1 = "members.account.suspension-lifted.v1";

    public static final String CHURCH_CHURCH_SUSPENDED_V1 = "church.church.suspended.v1";
    public static final String CHURCH_CHURCH_SUSPENSION_LIFTED_V1 = "church.church.suspension-lifted.v1";
    public static final String CHURCH_CHURCH_CLOSURE_REQUESTED_V1 = "church.church.closure-requested.v1";
    public static final String CHURCH_CHURCH_CLOSURE_CANCELLED_V1 = "church.church.closure-cancelled.v1";
    public static final String CHURCH_CHURCH_CLOSED_V1 = "church.church.closed.v1";
    public static final String CHURCH_CHURCH_CLOSED_MEMBER_NAMES_V1 = "church.church.closed-member-names.v1";

    public static final String CHAT_MESSAGE_POSTED_V1 = "chat.message.posted.v1";

    // One key per publishing module: a consumer of the message binds each of them by name.
    public static final String CHAT_CONTENT_REPORTED_V1 = "chat.content.reported.v1";
    public static final String CHURCH_CONTENT_REPORTED_V1 = "church.content.reported.v1";
    public static final String CHAT_MODERATION_ACTION_TAKEN_V1 = "chat.moderation.action-taken.v1";
    public static final String CHURCH_MODERATION_ACTION_TAKEN_V1 = "church.moderation.action-taken.v1";
    public static final String MEMBERS_MODERATION_ACTION_TAKEN_V1 = "members.moderation.action-taken.v1";

    public static final String BILLING_ENTITLEMENT_CHANGED_V1 = "billing.entitlement.changed.v1";
    public static final String BILLING_NOTICE_RAISED_V1 = "billing.notice.raised.v1";

    public static final String APPOINTMENTS_BOOKING_BOOKED_V1 = "appointments.booking.booked.v1";
    public static final String APPOINTMENTS_BOOKING_CONFIRMED_V1 = "appointments.booking.confirmed.v1";
    public static final String APPOINTMENTS_BOOKING_MOVED_V1 = "appointments.booking.moved.v1";
    public static final String APPOINTMENTS_BOOKING_CANCELLED_V1 = "appointments.booking.cancelled.v1";
    public static final String APPOINTMENTS_BOOKING_REMINDER_DUE_V1 = "appointments.booking.reminder-due.v1";
    public static final String APPOINTMENTS_BOOKING_MOVE_REQUESTED_V1 = "appointments.booking.move-requested.v1";
    public static final String APPOINTMENTS_CALENDAR_DELEGATE_ADDED_V1 = "appointments.calendar.delegate-added.v1";
    public static final String APPOINTMENTS_CALENDAR_DELEGATE_REMOVED_V1 = "appointments.calendar.delegate-removed.v1";

    public static final String PAYMENTS_MERCHANT_ACCOUNT_CHANGED_V1 = "payments.merchant-account.changed.v1";
    public static final String PAYMENTS_PAYMENT_SUCCEEDED_V1 = "payments.payment.succeeded.v1";
    public static final String PAYMENTS_PAYMENT_FAILED_V1 = "payments.payment.failed.v1";
    public static final String PAYMENTS_PAYMENT_REFUNDED_V1 = "payments.payment.refunded.v1";
    public static final String PAYMENTS_PAYMENT_DISPUTED_V1 = "payments.payment.disputed.v1";
    public static final String PAYMENTS_PAYOUT_CHANGED_V1 = "payments.payout.changed.v1";
    public static final String PAYMENTS_PROVIDER_STATUS_CHANGED_V1 = "payments.provider.status-changed.v1";
    public static final String PAYMENTS_PAYOUT_HOLD_CHANGED_V1 = "payments.payout-hold.changed.v1";

    private EventRoutes() {
    }
}
