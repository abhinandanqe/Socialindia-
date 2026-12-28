import { notifySubscribers } from "./program.ts"
import { getStorage } from "firebase-admin/storage"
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
const bucket = process.env.STUDIO_PRIVATE_BUCKET
  ? getStorage(app).bucket(process.env.STUDIO_PRIVATE_BUCKET)
  : null
studioServer(
  db,
  appId,
  getAuth(app),
  getAppCheck(app),
  bucket
    ? {
        async save(key, data, mime) {
          await bucket
            .file(key)
            .save(data, {
              resumable: false,
              validation: "crc32c",
              metadata: { contentType: mime, cacheControl: "private, no-store" },
            })
        },
        async read(key) {
          return (await bucket.file(key).download())[0]
        },
      }
    : undefined,
).listen(Number(process.env.PORT ?? 8080))

// A sleeping host catches up on the next active cycle. No second run overlaps locally.
async function notifications() {
  try {
    await notifySubscribers(db)
  } catch {
    console.error("Studio notification batch deferred")
  } finally {
    setTimeout(notifications, 60000).unref()
  }
}
if (process.env.STUDIO_NOTIFICATIONS === "enabled") void notifications()
