package com.ecclesiaflow.platform.rpc.s2s.inbound;

import com.ecclesiaflow.grpc.church.CanModerateGroupContentRequest;
import com.ecclesiaflow.grpc.church.CanModerateGroupContentResponse;
import com.ecclesiaflow.grpc.church.CheckAccountClosureRequest;
import com.ecclesiaflow.grpc.church.CheckAccountClosureResponse;
import com.ecclesiaflow.grpc.church.CheckBillingRightRequest;
import com.ecclesiaflow.grpc.church.CheckBillingRightResponse;
import com.ecclesiaflow.grpc.church.ChurchServiceGrpc;
import com.ecclesiaflow.grpc.church.GetBillingProfileRequest;
import com.ecclesiaflow.grpc.church.GetBillingProfileResponse;
import com.ecclesiaflow.grpc.church.GetMemberLeadersRequest;
import com.ecclesiaflow.grpc.church.GetMemberLeadersResponse;
import com.ecclesiaflow.grpc.church.ListMemberGroupsRequest;
import com.ecclesiaflow.grpc.church.ListMemberGroupsResponse;
import com.ecclesiaflow.grpc.church.OnSignupCompletedRequest;
import com.ecclesiaflow.grpc.church.OnSignupCompletedResponse;
import com.ecclesiaflow.grpc.church.RepublishActiveMembershipsRequest;
import com.ecclesiaflow.grpc.church.RepublishActiveMembershipsResponse;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** ChurchService grows by RPCs that church serves later: a build that annotates only the old ones must not start. */
@DisplayName("S2sScopeRegistry - over ChurchService")
class S2sScopeRegistryChurchServiceTest {

    @Test
    @DisplayName("a church build that annotates only the RPCs it served before does not start")
    void churchServiceWithoutTheBillingRpcs() {
        assertThatThrownBy(() -> new S2sScopeRegistry(List.of(new ChurchServiceBeforeBilling())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ecclesiaflow.church.ChurchService/CheckBillingRight")
                .hasMessageContaining("ecclesiaflow.church.ChurchService/GetBillingProfile")
                .hasMessageContaining("ecclesiaflow.church.ChurchService/GetMemberLeaders")
                .hasMessageContaining("ecclesiaflow.church.ChurchService/ListMemberGroups")
                .hasMessageNotContaining("ecclesiaflow.church.ChurchService/CanModerateGroupContent");
    }

    @Test
    @DisplayName("a church build that serves billing's RPCs but not GetMemberLeaders does not start")
    void churchServiceWithoutGetMemberLeaders() {
        assertThatThrownBy(() -> new S2sScopeRegistry(List.of(new ChurchServiceBeforeBackOffice())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ecclesiaflow.church.ChurchService/GetMemberLeaders")
                .hasMessageNotContaining("ecclesiaflow.church.ChurchService/GetBillingProfile");
    }

    @Test
    @DisplayName("a church build that serves every RPC but ListMemberGroups does not start")
    void churchServiceWithoutListMemberGroups() {
        assertThatThrownBy(() -> new S2sScopeRegistry(List.of(new ChurchServiceBeforeSharedSongs())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ecclesiaflow.church.ChurchService/ListMemberGroups")
                .hasMessageNotContaining("ecclesiaflow.church.ChurchService/GetMemberLeaders");
    }

    @Test
    @DisplayName("ListMemberGroups is keyed by its full gRPC name, with the scope only presentation holds")
    void churchServiceWithListMemberGroups() {
        S2sScopeRegistry reg = new S2sScopeRegistry(List.of(new ChurchServiceWithSharedSongs()));

        assertThat(reg.requiredScope("ecclesiaflow.church.ChurchService/ListMemberGroups"))
                .contains("ef:church:member-groups:read");
    }

    @Test
    @DisplayName("GetMemberLeaders is keyed by its full gRPC name, with the scope only auth holds")
    void churchServiceWithGetMemberLeaders() {
        S2sScopeRegistry reg = new S2sScopeRegistry(List.of(new ChurchServiceWithSharedSongs()));

        assertThat(reg.requiredScope("ecclesiaflow.church.ChurchService/GetMemberLeaders"))
                .contains("ef:church:leaders:read");
        assertThat(reg.requiredScope("ecclesiaflow.church.ChurchService/CheckBillingRight"))
                .contains("ef:church:billing-right:read");
    }

    /** ChurchService as church served it before billing's RPCs were added. */
    static class ChurchServiceBeforeBilling extends ChurchServiceGrpc.ChurchServiceImplBase {

        @S2sScopeRequired("ef:church:signup:activate")
        @Override
        public void onSignupCompleted(OnSignupCompletedRequest request,
                                      StreamObserver<OnSignupCompletedResponse> response) {
        }

        @S2sScopeRequired("ef:church:membership:backfill")
        @Override
        @SuppressWarnings("deprecation")
        public void republishActiveMemberships(RepublishActiveMembershipsRequest request,
                                               StreamObserver<RepublishActiveMembershipsResponse> response) {
        }

        @S2sScopeRequired("ef:church:account-closure:read")
        @Override
        public void checkAccountClosure(CheckAccountClosureRequest request,
                                        StreamObserver<CheckAccountClosureResponse> response) {
        }

        @S2sScopeRequired("ef:church:group-moderation:read")
        @Override
        public void canModerateGroupContent(CanModerateGroupContentRequest request,
                                            StreamObserver<CanModerateGroupContentResponse> response) {
        }
    }

    /** ChurchService as church serves it with billing's RPCs, before the back-office's. */
    static class ChurchServiceBeforeBackOffice extends ChurchServiceBeforeBilling {

        @S2sScopeRequired("ef:church:billing-right:read")
        @Override
        public void checkBillingRight(CheckBillingRightRequest request,
                                      StreamObserver<CheckBillingRightResponse> response) {
        }

        @S2sScopeRequired("ef:church:billing-profile:read")
        @Override
        public void getBillingProfile(GetBillingProfileRequest request,
                                      StreamObserver<GetBillingProfileResponse> response) {
        }
    }

    /** ChurchService as church serves it with the back-office's RPC, before the shared songs'. */
    static class ChurchServiceBeforeSharedSongs extends ChurchServiceBeforeBackOffice {

        @S2sScopeRequired("ef:church:leaders:read")
        @Override
        public void getMemberLeaders(GetMemberLeadersRequest request,
                                     StreamObserver<GetMemberLeadersResponse> response) {
        }
    }

    /** ChurchService with every RPC annotated, ListMemberGroups included. */
    static class ChurchServiceWithSharedSongs extends ChurchServiceBeforeSharedSongs {

        @S2sScopeRequired("ef:church:member-groups:read")
        @Override
        public void listMemberGroups(ListMemberGroupsRequest request,
                                     StreamObserver<ListMemberGroupsResponse> response) {
        }
    }
}
