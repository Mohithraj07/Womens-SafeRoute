package com.saferoute.mobile.network;

import java.util.List;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.Path;

public interface SosApi {

    @POST("sos/activate")
    Call<AuthModels.ApiEnvelope<SosModels.SosEventDto>> activateSos(
            @Body SosModels.ActivateSosRequest request);

    @POST("sos/{sosId}/cancel")
    Call<AuthModels.ApiEnvelope<SosModels.SosEventDto>> cancelSos(
            @Path("sosId") String sosId,
            @Body SosModels.CancelSosRequest request);

    @POST("sos/{sosId}/retry")
    Call<AuthModels.ApiEnvelope<SosModels.SosEventDto>> retryFailedDeliveries(
            @Path("sosId") String sosId);

    @GET("sos")
    Call<AuthModels.ApiEnvelope<List<SosModels.SosEventDto>>> getSosHistory();

    @GET("sos/emergency-resources")
    Call<AuthModels.ApiEnvelope<SosModels.EmergencyResourcesResponse>> getEmergencyResources();
}
