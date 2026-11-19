export type TestReview = { id:string; caseId:string; caseVersion:number; title:string; status:string; reviewerIssuer:string; reviewerSubject:string; decision:string|null; notes:string|null }
export type PersonalTestReviewOpen = { project:{tenant:string;project:string;name:string}; review:TestReview }
