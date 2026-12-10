package com.saferoute.mobile.network;

import java.util.List;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.Path;

public interface JourneyApi {

    @POST("journeys")
    Call<AuthModels.ApiEnvelope<JourneyModels.JourneyDetailDto>> planJourney(
            @Body JourneyModels.PlanJourneyRequest request);

    @GET("journeys")
    Call<AuthModels.ApiEnvelope<List<JourneyModels.JourneyDto>>> listJourneys();

    @GET("journeys/{journeyId}")
    Call<AuthModels.ApiEnvelope<JourneyModels.JourneyDetailDto>> getJourney(
            @Path("journeyId") String journeyId);

    @POST("journeys/{journeyId}/start")
    Call<AuthModels.ApiEnvelope<JourneyModels.JourneyDto>> startJourney(
            @Path("journeyId") String journeyId,
            @Body JourneyModels.StartJourneyRequest request);

    @POST("journeys/{journeyId}/complete")
    Call<AuthModels.ApiEnvelope<JourneyModels.JourneyDto>> completeJourney(
            @Path("journeyId") String journeyId);

    @POST("journeys/{journeyId}/locations")
    Call<AuthModels.ApiEnvelope<JourneyModels.LocationIngestResultDto>> ingestLocation(
            @Path("journeyId") String journeyId,
            @Body JourneyModels.IngestLocationRequest request);

    @POST("journeys/{journeyId}/incident-hold")
    Call<AuthModels.ApiEnvelope<Object>> placeIncidentHold(
            @Path("journeyId") String journeyId,
            @Body JourneyModels.IncidentHoldRequest request);
}
