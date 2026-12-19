export interface SafetyConfidenceDisplay {
  level: 'UNAVAILABLE' | 'LOW' | 'MODERATE' | 'SUPPORTED';
  bannerMessage: string;
  subMessage: string;
}

export function describeSafetyConfidence(
  confidenceScore: number,
  missingDataIndicators?: string,
): SafetyConfidenceDisplay {
  if (!Number.isFinite(confidenceScore) || confidenceScore <= 0) {
    return {
      level: 'UNAVAILABLE',
      bannerMessage: 'Safety information unavailable — this route has not been verified.',
      subMessage:
        'Estimated score uses the neutral 50.0 baseline. Missing or stale observations reduce confidence; do not treat this as a safe route.',
    };
  }
  if (confidenceScore < 0.5) {
    return {
      level: 'LOW',
      bannerMessage: 'Safety information unavailable — limited coverage; this route has not been verified.',
      subMessage: missingDataIndicators
        ? `Missing/stale factors (${missingDataIndicators}) reduce confidence.`
        : 'Partial or stale safety observations reduce confidence.',
    };
  }
  if (confidenceScore < 0.8) {
    return {
      level: 'MODERATE',
      bannerMessage: 'Moderate safety-data coverage (comparative estimate only).',
      subMessage: 'Calculated score is a comparative heuristic, not a guarantee of personal safety.',
    };
  }
  return {
    level: 'SUPPORTED',
    bannerMessage: 'Supported by recent safety-factor observations (comparative estimate only).',
    subMessage: 'Calculated score is a comparative heuristic, never a guarantee of safety.',
  };
}
