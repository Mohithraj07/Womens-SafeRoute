package com.saferoute.mobile.network;

import retrofit2.Call;
import retrofit2.http.GET;

public interface HealthApi {
    @GET("health")
    Call<HealthResponse> getHealth();
}
