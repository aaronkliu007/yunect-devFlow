export type TestReview = { id:string; caseId:string; caseVersion:number; title:string; status:string; reviewerIssuer:string; reviewerSubject:string; decision:string|null; notes:string|null; createdAt?:string|null; completedAt?:string|null }
export type TestReviewDisposition = { reviewId:string; revision:number; handled:boolean }
export type PersonalTestReviewOpen = { project:{tenant:string;project:string;name:string}; review:TestReview; caseNumber?:number|null; disposition?:TestReviewDisposition|null }
