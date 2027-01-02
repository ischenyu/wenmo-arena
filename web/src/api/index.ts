import { adminApi } from './admin'
import { authApi } from './auth'
import { catalogApi, systemApi } from './catalog'
import { duelApi } from './duel'
import { practiceApi } from './practice'

// Single convenience object for call sites. The keys mirror the public REST
// routes, while the feature modules can also be imported directly.
export const api = {
  ...systemApi,
  ...catalogApi,
  ...authApi,

  startPractice: practiceApi.start,
  answerPractice: practiceApi.answer,

  startFaceLocal: duelApi.startLocal,
  startFaceToFace: duelApi.startOnline,
  getFaceToFace: duelApi.get,
  answerFaceToFace: duelApi.answer,
  readyFaceToFace: duelApi.ready,

  adminStats: adminApi.stats,
  adminAnnouncements: adminApi.announcements,
  createAnnouncement: adminApi.createAnnouncement,
  updateAnnouncement: adminApi.updateAnnouncement,
  deleteAnnouncement: adminApi.deleteAnnouncement,
  securityEvents: adminApi.securityEvents,
  adminWorks: adminApi.works,
  adminCreateWork: adminApi.createWork,
  adminUpdateWork: adminApi.updateWork,
  adminDeleteWork: adminApi.deleteWork,
  adminQuestions: adminApi.questions,
  adminCreateQuestion: adminApi.createQuestion,
  adminUpdateQuestion: adminApi.updateQuestion,
  adminDeleteQuestion: adminApi.deleteQuestion,
  adminUsers: adminApi.users,
  adminUpdateUser: adminApi.updateUser,
  analyticsOverview: adminApi.analyticsOverview,
  analyticsPlayers: adminApi.analyticsPlayers,
  analyticsPlayer: adminApi.analyticsPlayer,
  riskSuspects: adminApi.riskSuspects,
  riskScan: adminApi.riskScan,
  adminClientLogs: adminApi.clientLogs,
  adminClientLog: adminApi.clientLog,
  adminDeleteClientLog: adminApi.deleteClientLog,
}

export { APIError, getAPIToken, setAPIToken } from './client'
export { adminApi, authApi, catalogApi, duelApi, practiceApi, systemApi }
export type { FaceLocalRequest, FaceOnlineRequest } from './duel'
export type { RequestOptions } from './client'
