package com.saferoute.mobile.network;

import java.util.List;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.PATCH;
import retrofit2.http.POST;
import retrofit2.http.Path;

public interface AuthApi {

    @POST("auth/register")
    Call<AuthModels.ApiEnvelope<AuthModels.RegisterData>> register(@Body AuthModels.RegisterRequest request);

    @POST("auth/verify-otp")
    Call<AuthModels.ApiEnvelope<Void>> verifyOtp(@Body AuthModels.VerifyOtpRequest request);

    @POST("auth/resend-otp")
    Call<AuthModels.ApiEnvelope<AuthModels.OtpDispatchData>> resendOtp(@Body AuthModels.ResendOtpRequest request);

    @POST("auth/login")
    Call<AuthModels.ApiEnvelope<AuthModels.AuthData>> login(@Body AuthModels.LoginRequest request);

    @POST("auth/refresh")
    Call<AuthModels.ApiEnvelope<AuthModels.AuthData>> refresh(@Body AuthModels.RefreshRequest request);

    @POST("auth/logout")
    Call<AuthModels.ApiEnvelope<Void>> logout(@Body AuthModels.RefreshRequest request);

    @POST("auth/logout-all")
    Call<AuthModels.ApiEnvelope<Void>> logoutAll();

    @POST("auth/forgot-password")
    Call<AuthModels.ApiEnvelope<AuthModels.OtpDispatchData>> forgotPassword(@Body AuthModels.ForgotPasswordRequest request);

    @POST("auth/reset-password")
    Call<AuthModels.ApiEnvelope<Void>> resetPassword(@Body AuthModels.ResetPasswordRequest request);

    @POST("auth/change-password")
    Call<AuthModels.ApiEnvelope<Void>> changePassword(@Body AuthModels.ChangePasswordRequest request);

    @GET("users/me")
    Call<AuthModels.ApiEnvelope<AuthModels.UserProfile>> getProfile();

    @PATCH("users/me")
    Call<AuthModels.ApiEnvelope<AuthModels.UserProfile>> updateProfile(@Body AuthModels.UpdateProfileRequest request);

    @GET("users/me/sessions")
    Call<AuthModels.ApiEnvelope<List<AuthModels.SessionItem>>> listSessions(
            @Header("X-Refresh-Token") String refreshToken);

    @DELETE("users/me/sessions/{sessionId}")
    Call<AuthModels.ApiEnvelope<Void>> revokeSession(@Path("sessionId") String sessionId);

    @DELETE("users/me/sessions/others")
    Call<AuthModels.ApiEnvelope<Void>> revokeOtherSessions(
            @Header("X-Refresh-Token") String refreshToken);
}
