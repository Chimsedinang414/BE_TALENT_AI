export interface CurrentJob {
    jobId: string;
    version: number;
    jobDescription: string;
}

export interface CurrentJobProvider {
    getCurrentJob(jobId: string): Promise<CurrentJob>;
}
