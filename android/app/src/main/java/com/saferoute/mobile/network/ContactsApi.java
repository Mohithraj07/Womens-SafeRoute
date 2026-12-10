package com.saferoute.mobile.network;

import java.util.List;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.PATCH;
import retrofit2.http.POST;
import retrofit2.http.Path;

public interface ContactsApi {

    @GET("contacts")
    Call<AuthModels.ApiEnvelope<List<ContactModels.EmergencyContact>>> listContacts();

    @GET("contacts/{contactId}")
    Call<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> getContact(@Path("contactId") String contactId);

    @POST("contacts")
    Call<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> createContact(
            @Body ContactModels.CreateContactRequest request);

    @PATCH("contacts/{contactId}")
    Call<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> updateContact(
            @Path("contactId") String contactId,
            @Body ContactModels.UpdateContactRequest request);

    @DELETE("contacts/{contactId}")
    Call<AuthModels.ApiEnvelope<Void>> deleteContact(@Path("contactId") String contactId);

    @PATCH("contacts/priorities")
    Call<AuthModels.ApiEnvelope<List<ContactModels.EmergencyContact>>> reorderPriorities(
            @Body ContactModels.ReorderPrioritiesRequest request);

    @POST("contacts/{contactId}/verify/send")
    Call<AuthModels.ApiEnvelope<AuthModels.OtpDispatchData>> sendVerificationOtp(
            @Path("contactId") String contactId);

    @POST("contacts/{contactId}/verify/confirm")
    Call<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> confirmVerificationOtp(
            @Path("contactId") String contactId,
            @Body ContactModels.ConfirmOtpRequest request);

    @POST("contacts/{contactId}/invite")
    Call<AuthModels.ApiEnvelope<ContactModels.ContactInvitationResult>> sendInvitation(
            @Path("contactId") String contactId);

    @POST("contacts/{contactId}/consent/revoke")
    Call<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> revokeConsent(
            @Path("contactId") String contactId);

    @POST("contacts/invitations/respond")
    Call<AuthModels.ApiEnvelope<Void>> respondToInvitation(
            @Body ContactModels.RespondInvitationRequest request);
}
