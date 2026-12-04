// Changing the JD input format must invalidate cached scores as well as model changes.
const JOB_INPUT_VERSION = "required-skills-v1";

export function getMatchingModelVersion(): string {
    return `${process.env.MATCHING_MODEL_VERSION ?? "v1"}:${JOB_INPUT_VERSION}`;
}
