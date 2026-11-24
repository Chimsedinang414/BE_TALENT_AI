export interface FieldScore {
    score: number;
    status: string;
    evidence: string;
    requirement: string;
    reason: string;
    model: string;
}

export interface MatchDetails {
    score: number;
    semantic_score: number;
    skill_score: number;
    matched_skills: string[];
    missing_skills: string[];
    explanation: string;
    field_scores: Record<string, FieldScore>;
}

export function isValidMatchDetails(details: MatchDetails): boolean {
    const isPercentage = (value: number) =>
        Number.isFinite(value) && value >= 0 && value <= 100;

    return (
        isPercentage(details.score) &&
        isPercentage(details.semantic_score) &&
        isPercentage(details.skill_score) &&
        Array.isArray(details.matched_skills) &&
        details.matched_skills.every((skill) => typeof skill === "string") &&
        Array.isArray(details.missing_skills) &&
        details.missing_skills.every((skill) => typeof skill === "string") &&
        typeof details.explanation === "string" &&
        details.field_scores !== null &&
        typeof details.field_scores === "object" &&
        !Array.isArray(details.field_scores) &&
        Object.values(details.field_scores).every(
            (field) =>
                field !== null &&
                typeof field === "object" &&
                isPercentage(field.score) &&
                typeof field.status === "string" &&
                typeof field.evidence === "string" &&
                typeof field.requirement === "string" &&
                typeof field.reason === "string" &&
                typeof field.model === "string",
        )
    );
}
