import { isValidMatchDetails, type MatchDetails } from "./match-details.js";

export type MatchResultType = "PREVIEW" | "APPLICATION";
export type MatchResultStatus = "PENDING" | "SCORED" | "FAILED";
export class DomainError extends Error {
    constructor(message: string) {
        super(message);
        this.name = new.target.name;
    }
}
export class InvalidScoreError extends DomainError {}
export class InvalidTransitionError extends DomainError {}
export class InvalidMatchResultError extends DomainError {}

export interface MatchResultProps {
    id: string;
    type: MatchResultType;
    status: MatchResultStatus;
    cvId: string;
    jobId: string;
    candidateId?: string;
    applicationId?: string;
    jobVersion: number;
    cvHash: string;
    modelVersion: string;
    details?: MatchDetails;
    errorCode?: string;
    createdAt: Date;
    updatedAt: Date;
    attemptCount: number;
    scoredAt?: Date;
}

export interface MatchInputVersion {
    jobVersion: number;
    cvHash: string;
    modelVersion: string;
}

export class MatchResult {
    private constructor(private props: MatchResultProps) {}

    // Tạo mới: luôn bắt đầu ở PENDING
    static createPreview(
        input: {
            id: string;
            candidateId: string;
            cvId: string;
            jobId: string;
        } & MatchInputVersion,
        now = new Date(),
    ): MatchResult {
        if (!input.candidateId) {
            throw new InvalidMatchResultError(
                "PREVIEW result requires candidateId",
            );
        }
        MatchResult.validateInputVersion(input);
        return new MatchResult({
            ...input,
            type: "PREVIEW",
            status: "PENDING",
            createdAt: now,
            updatedAt: now,
            attemptCount: 0,
        });
    }

    static createForApplication(
        input: {
            id: string;
            cvId: string;
            jobId: string;
            applicationId: string;
        } & MatchInputVersion,
        now = new Date(),
    ): MatchResult {
        if (!input.applicationId) {
            throw new InvalidMatchResultError(
                "APPLICATION result requires applicationId",
            );
        }
        MatchResult.validateInputVersion(input);
        return new MatchResult({
            ...input,
            type: "APPLICATION",
            status: "PENDING",
            createdAt: now,
            updatedAt: now,
            attemptCount: 0,
        });
    }

    static restore(props: MatchResultProps): MatchResult {
        MatchResult.validateInputVersion(props);
        if (!Number.isInteger(props.attemptCount) || props.attemptCount < 0) {
            throw new InvalidMatchResultError(
                "attemptCount must be a non-negative integer",
            );
        }
        if (props.type === "APPLICATION" && !props.applicationId) {
            throw new InvalidMatchResultError(
                "APPLICATION result requires applicationId",
            );
        }
        if (props.type === "PREVIEW" && props.applicationId) {
            throw new InvalidMatchResultError(
                "PREVIEW result must not have applicationId",
            );
        }
        if (props.type === "PREVIEW" && !props.candidateId) {
            throw new InvalidMatchResultError(
                "PREVIEW result requires candidateId",
            );
        }
        if (
            props.status === "PENDING" &&
            (props.details !== undefined ||
                props.scoredAt !== undefined ||
                props.errorCode !== undefined)
        ) {
            throw new InvalidMatchResultError(
                "PENDING result must not have an outcome",
            );
        }
        if (
            props.status === "SCORED" &&
            (props.details === undefined ||
                !isValidMatchDetails(props.details) ||
                props.scoredAt === undefined ||
                props.errorCode !== undefined)
        ) {
            throw new InvalidMatchResultError(
                "SCORED result requires a valid score and scoredAt",
            );
        }
        if (
            props.status === "FAILED" &&
            (!props.errorCode?.trim() ||
                props.details !== undefined ||
                props.scoredAt !== undefined)
        ) {
            throw new InvalidMatchResultError(
                "FAILED result requires errorCode and no score",
            );
        }
        return new MatchResult({
            ...props,
            details:
                props.details === undefined
                    ? undefined
                    : structuredClone(props.details),
        });
    }

    markScored(details: MatchDetails, now = new Date()): void {
        this.assertPending("SCORED");
        if (!isValidMatchDetails(details)) {
            throw new InvalidScoreError(
                "match details contain invalid scores or fields",
            );
        }
        this.props.status = "SCORED";
        this.props.details = structuredClone(details);
        this.props.scoredAt = now;
        this.props.updatedAt = now;
        this.props.errorCode = undefined;
    }

    markFailed(errorCode: string, now = new Date()): void {
        this.assertPending("FAILED");
        if (!errorCode || !errorCode.trim()) {
            throw new InvalidMatchResultError("errorCode is required");
        }
        this.props.status = "FAILED";
        this.props.errorCode = errorCode;
        this.props.updatedAt = now;
    }

    private static validateInputVersion(input: MatchInputVersion): void {
        if (
            !Number.isInteger(input.jobVersion) ||
            input.jobVersion < 1 ||
            !input.cvHash?.trim() ||
            !input.modelVersion?.trim()
        ) {
            throw new InvalidMatchResultError(
                "jobVersion, cvHash and modelVersion are required",
            );
        }
    }

    private assertPending(target: MatchResultStatus): void {
        if (this.props.status !== "PENDING") {
            throw new InvalidTransitionError(
                `cannot move ${this.props.status} -> ${target}`,
            );
        }
    }

    get id() {
        return this.props.id;
    }
    get type() {
        return this.props.type;
    }
    get status() {
        return this.props.status;
    }
    get cvId() {
        return this.props.cvId;
    }
    get jobId() {
        return this.props.jobId;
    }
    get candidateId() {
        return this.props.candidateId;
    }
    get applicationId() {
        return this.props.applicationId;
    }
    get jobVersion() {
        return this.props.jobVersion;
    }
    get cvHash() {
        return this.props.cvHash;
    }
    get modelVersion() {
        return this.props.modelVersion;
    }
    get updatedAt() {
        return this.props.updatedAt;
    }
    get attemptCount() {
        return this.props.attemptCount;
    }
    get score() {
        return this.props.details?.score;
    }
    get details() {
        return this.props.details === undefined
            ? undefined
            : structuredClone(this.props.details);
    }
    get errorCode() {
        return this.props.errorCode;
    }
    get createdAt() {
        return this.props.createdAt;
    }
    get scoredAt() {
        return this.props.scoredAt;
    }

    toProps(): MatchResultProps {
        return { ...this.props, details: this.details };
    }
}
