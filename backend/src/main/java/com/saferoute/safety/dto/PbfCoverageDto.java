package com.saferoute.safety.dto;

public record PbfCoverageDto(
        String datasetName,
        boolean available,
        long fileSizeBytes,
        Double south,
        Double west,
        Double north,
        Double east,
        String coverageDisclaimer
) {}
