export interface CandidateResume {
    id: string;
    cvId?: string;
    userId: string;
    fileUrl: string;
    fileName: string;
    contentType: string;
}

export interface CandidateResumeProvider {
    getOwnedResume(cvId: string, bearer: string): Promise<CandidateResume>;
    download(resume: CandidateResume): Promise<{ document: Uint8Array; hash: string }>;
}
