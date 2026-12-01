// Run this once from a trusted computer after installing firebase-admin.
// Keep your service-account JSON private and NEVER commit it to GitHub.
const admin = require("firebase-admin");

admin.initializeApp({
  credential: admin.credential.applicationDefault()
});

const uid = process.argv[2];
if (!uid) {
  console.error("Usage: node scripts/set-admin.js FIREBASE_AUTH_UID");
  process.exit(1);
}

admin.auth().setCustomUserClaims(uid, { admin: true })
  .then(() => {
    console.log(`Admin role enabled for UID: ${uid}`);
    process.exit(0);
  })
  .catch((error) => {
    console.error(error);
    process.exit(1);
  });
