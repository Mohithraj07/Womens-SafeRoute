package com.saferoute.safety.dto;

import java.util.UUID;

public record PbfIngestRequest(
        Double south,
        Double west,
        Double north,
        Double east,
        UUID resumeRunId
) {}
