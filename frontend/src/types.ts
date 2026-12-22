export type User = {id:number; username:string; displayName:string; role:'STUDENT'|'ADMIN'; enabled:boolean}
export type Session = {token:string; user:User}
export type Topic = {id:number; name:string; directions:string; summary:string}
export type Question = {
  id:number; family:string; revision:number; topicId:number; concept:string
  difficulty:string; kind:string; prompt:string
}
export type Catalog = {topics:Topic[]; questions:Question[]}
export type Progress = {
  family:string; favorite:boolean; review:boolean; mastery:string; attempts:number
  lastAt:string|null; originInterview:number|null
}
export type Feedback = {id:number; questionId:number; message:string; reply:string; createdAt:string}
export type Source = {id:number; title:string; url:string; revision:number; quote:string; withdrawn:boolean}
export type Explanation = {reference:string; points:string[]; sources:Source[]}
