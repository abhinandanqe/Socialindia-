import { initializeApp } from "https://www.gstatic.com/firebasejs/11.0.2/firebase-app.js";
import {
  getAuth,
  onAuthStateChanged,
  signInWithEmailAndPassword,
  createUserWithEmailAndPassword,
  signInWithPopup,
  GoogleAuthProvider,
  sendPasswordResetEmail,
  signOut,
  updateProfile
} from "https://www.gstatic.com/firebasejs/11.0.2/firebase-auth.js";
import {
  getFirestore,
  collection,
  doc,
  getDoc,
  getDocs,
  setDoc,
  addDoc,
  updateDoc,
  deleteDoc,
  onSnapshot,
  runTransaction,
  query,
  where,
  orderBy,
  limit,
  startAfter,
  increment,
  arrayUnion,
  arrayRemove,
  serverTimestamp
} from "https://www.gstatic.com/firebasejs/11.0.2/firebase-firestore.js";
import {
  getDatabase,
  ref as rtdbRef,
  get as rtdbGet,
  set as rtdbSet,
  update as rtdbUpdate,
  push as rtdbPush,
  onValue as rtdbOnValue
} from "https://www.gstatic.com/firebasejs/11.0.2/firebase-database.js";
import {
  getStorage,
  ref as storageRef,
  uploadBytesResumable,
  getDownloadURL
} from "https://www.gstatic.com/firebasejs/11.0.2/firebase-storage.js";

// Matches app/google-services.json ("socialindia-2cdf0") so Web/PWA and Android APK share live data
export const firebaseConfig = {
  apiKey: "AIzaSyD6Nkb0hkUvBDIdaHaBQ0k3bQt3L2cXEs0",
  authDomain: "socialindia-2cdf0.firebaseapp.com",
  databaseURL: "https://socialindia-2cdf0-default-rtdb.firebaseio.com",
  projectId: "socialindia-2cdf0",
  storageBucket: "socialindia-2cdf0.firebasestorage.app",
  messagingSenderId: "487640681269",
  appId: "1:487640681269:android:b9a47ab8d239bc8dc8da7c"
};

export const GITHUB_REPO = "abhinandanqe/Socialindia-";
export const GITHUB_RELEASES_API = `https://api.github.com/repos/${GITHUB_REPO}/releases/latest`;
export const GITHUB_RELEASES_PAGE = `https://github.com/${GITHUB_REPO}/releases`;
export const FUNCTIONS_US_CENTRAL = "https://us-central1-socialindia-2cdf0.cloudfunctions.net";
export const FUNCTIONS_ASIA_SOUTH = "https://asia-south1-socialindia-2cdf0.cloudfunctions.net";

export const app = initializeApp(firebaseConfig);
export const auth = getAuth(app);
export const db = getFirestore(app);
export const rtdb = getDatabase(app);
export const storage = getStorage(app);
export const googleProvider = new GoogleAuthProvider();

export {
  onAuthStateChanged,
  signInWithEmailAndPassword,
  createUserWithEmailAndPassword,
  signInWithPopup,
  sendPasswordResetEmail,
  signOut,
  updateProfile,
  collection,
  doc,
  getDoc,
  getDocs,
  setDoc,
  addDoc,
  updateDoc,
  deleteDoc,
  onSnapshot,
  runTransaction,
  query,
  where,
  orderBy,
  limit,
  startAfter,
  increment,
  arrayUnion,
  arrayRemove,
  serverTimestamp,
  rtdbRef,
  rtdbGet,
  rtdbSet,
  rtdbUpdate,
  rtdbPush,
  rtdbOnValue,
  storageRef,
  uploadBytesResumable,
  getDownloadURL
};
