import { initializeApp, applicationDefault } from "firebase-admin/app"
import { getAuth } from "firebase-admin/auth"
import { getFirestore } from "firebase-admin/firestore"
import { getAppCheck } from "firebase-admin/app-check"
import { studioServer } from "./http.ts"

const projectId = process.env.GOOGLE_CLOUD_PROJECT,
  appId = process.env.STUDIO_ANDROID_APP_ID
if (!projectId || !appId || process.env.FIRESTORE_EMULATOR_HOST || process.env.FIREBASE_AUTH_EMULATOR_HOST)
  throw Error("Set the project and Android application ID. Do not run this server against emulators.")
const app = initializeApp({ projectId, credential: applicationDefault() })
const db = getFirestore(app)
studioServer(db, appId, getAuth(app), getAppCheck(app)).listen(Number(process.env.PORT ?? 8080))
