import { onCall, HttpsError } from "firebase-functions/v2/https";
import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore, FieldValue } from "firebase-admin/firestore";

initializeApp();

export const createUser = onCall(async (request) => {
  if (!request.auth || request.auth.token.admin !== true) {
    throw new HttpsError("permission-denied", "Only an administrator can create accounts.");
  }
  const email = String(request.data?.email || "").trim().toLowerCase();
  const password = String(request.data?.password || "");
  const displayName = String(request.data?.displayName || "").trim();

  if (!email || !email.includes("@") || password.length < 6 || !displayName) {
    throw new HttpsError("invalid-argument", "Enter a valid email, name, and password of at least 6 characters.");
  }
  try {
    const user = await getAuth().createUser({ email, password, displayName, disabled: false });
    await getFirestore().collection("users").doc(user.uid).set({
      email, displayName, role: "user", createdAt: FieldValue.serverTimestamp()
    });
    return { uid: user.uid, email };
  } catch (e: any) {
    throw new HttpsError("already-exists", e?.message || "Could not create account.");
  }
});
