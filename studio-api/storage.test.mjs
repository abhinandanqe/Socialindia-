// Runs only under Firebase's local Storage emulator, without production credentials.
import { initializeTestEnvironment, assertFails, assertSucceeds } from "@firebase/rules-unit-testing"
import { readFile } from "node:fs/promises"
import { getBytes, ref, uploadBytes, deleteObject } from "firebase/storage"

const host = process.env.FIREBASE_STORAGE_EMULATOR_HOST
if (host !== "127.0.0.1:9399") throw Error("Use the isolated local Storage emulator")
const env = await initializeTestEnvironment({
  projectId: "demo-studio176",
  storage: { host: "127.0.0.1", port: 9399, rules: await readFile("../storage.rules","utf8") },
})
try {
  const path = "studio_private/media/secret"
  await env.withSecurityRulesDisabled(async ctx => {
    await uploadBytes(ref(ctx.storage(),path),new Uint8Array([1,2,3]))
  })
  for (const user of [env.unauthenticatedContext(),env.authenticatedContext("owner"),env.authenticatedContext("mod",{admin:true})]) {
    const file = ref(user.storage(),path)
    await assertFails(getBytes(file))
    await assertFails(uploadBytes(file,new Uint8Array([1])))
    await assertFails(deleteObject(file))
  }
  const publicPhoto = ref(env.authenticatedContext("creator").storage(),"media/test/photo.jpg")
  await assertSucceeds(uploadBytes(publicPhoto,new Uint8Array([2]),{contentType:"image/jpeg"}))
  await assertSucceeds(getBytes(publicPhoto))
  console.log("PASS: denied 9 private file operations and preserved public media access")
} finally {
  await env.cleanup()
}
