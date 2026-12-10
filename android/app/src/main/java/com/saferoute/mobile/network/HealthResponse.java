package com.saferoute.mobile.network;

public class HealthResponse {
    public boolean success;
    public String message;
    public Data data;

    public static class Data {
        public String status;
        public String service;
        public String version;
        public String environment;
        public String timestamp;
    }
}
