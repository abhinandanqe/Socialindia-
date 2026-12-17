import {
  auth,
  db,
  rtdb,
  storage,
  googleProvider,
  FUNCTIONS_US_CENTRAL,
  GITHUB_REPO,
  GITHUB_RELEASES_API,
  GITHUB_RELEASES_PAGE,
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
  increment,
  arrayUnion,
  arrayRemove,
  serverTimestamp,
  rtdbRef,
  rtdbGet,
  rtdbSet,
  rtdbUpdate,
  rtdbOnValue,
  storageRef,
  uploadBytesResumable,
  getDownloadURL
} from "./firebase-config.js";
import {
  resolveImageUrl,
  resolveVideoUrl,
  resolveVideoPosterUrl,
  isVideoUrl,
  isLocalDevicePath
} from "./media.js";

const userProfileCache = new Map();

export const DAILY_STREAK_REWARDS = [15, 25, 40, 60, 85, 115, 200];

export function todayDateKey() {
  const d = new Date();
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, "0");
  const day = String(d.getDate()).padStart(2, "0");
  return `${y}-${m}-${day}`;
}

export function toMillis(raw) {
  if (!raw) return 0;
  if (typeof raw === "number") return raw;
  if (typeof raw.toMillis === "function") return raw.toMillis();
  if (typeof raw.seconds === "number") return raw.seconds * 1000;
  const t = Date.parse(String(raw));
  return Number.isFinite(t) ? t : 0;
}

export function timeAgo(ms) {
  if (!ms) return "Just now";
  const diff = Math.max(0, Date.now() - ms);
  const s = Math.floor(diff / 1000);
  if (s < 60) return `${s}s`;
  const m = Math.floor(s / 60);
  if (m < 60) return `${m}m`;
  const h = Math.floor(m / 60);
  if (h < 24) return `${h}h`;
  const d = Math.floor(h / 24);
  if (d < 7) return `${d}d`;
  const w = Math.floor(d / 7);
  return `${w}w`;
}

export function formatCompactCount(n) {
  const num = Number(n || 0);
  if (num >= 1_000_000) return `${(num / 1_000_000).toFixed(1).replace(/\.0$/, "")}M`;
  if (num >= 1_000) return `${(num / 1_000).toFixed(1).replace(/\.0$/, "")}K`;
  return String(num);
}

export function normalizeUserDoc(id, data = {}) {
  const rawAvatar = data.profilePicUrl || data.avatarUrl || data.avatar_url || "";
  return {
    id,
    uid: data.uid || id,
    username: data.username || "user",
    displayName: data.name || data.displayName || data.username || "Social India User",
    email: data.email || "",
    avatarUrl: resolveImageUrl(rawAvatar),
    bio: data.bio || "",
    websiteUrl: data.websiteUrl || data.businessWebsite || "",
    isVerified: Boolean(data.isVerified),
    verificationBadgeUrl: data.verificationBadgeUrl || "",
    followerCount: Number(data.followerCount || data.followersCount || 0),
    followingCount: Number(data.followingCount || 0),
    coins: Number(data.coins || 0),
    walletBalance: Number(data.walletBalance || 0),
    streakDay: Number(data.streakDay || 0),
    lastCheckInDate: data.lastCheckInDate || "",
    isAdmin: Boolean(data.isAdmin),
    isDeactivated: Boolean(data.isDeactivated),
    isBanned: Boolean(data.isBanned),
    isPrivate: Boolean(data.isPrivate),
    status: data.status || "offline"
  };
}

export function normalizePostDoc(id, data = {}) {
  const rawUrl = data.postUrl || (Array.isArray(data.postUrls) && data.postUrls[0]) || "";
  const rawList = Array.isArray(data.postUrls) && data.postUrls.length ? data.postUrls : (rawUrl ? [rawUrl] : []);
  const cleanUrls = rawList.filter((u) => u && !isLocalDevicePath(u));
  const primaryRaw = cleanUrls[0] || rawUrl;
  const video = isVideoUrl(primaryRaw, data.mediaType);
  const resolvedMedia = cleanUrls.map((u) =>
    isVideoUrl(u, data.mediaType) ? resolveVideoUrl(u) : resolveImageUrl(u)
  ).filter(Boolean);

  const vw = Number(data.videoWidth || 0);
  const vh = Number(data.videoHeight || 0);
  const ar = Number(data.aspectRatio || 0) || (vw > 0 && vh > 0 ? vw / vh : 0);
  const authorAvatar = resolveImageUrl(data.userAvatarUrl || data.userProfilePic || "");
  return {
    id,
    userId: data.userId || data.creatorId || "",
    username: data.username || "socialindia",
    displayName: data.userDisplayName || data.username || "",
    authorAvatar,
    isUserVerified: Boolean(data.isUserVerified),
    badgeUrl: data.userVerificationBadgeUrl || "",
    isVideo: video,
    rawUrl: primaryRaw,
    mediaUrls: resolvedMedia.length ? resolvedMedia : [video ? resolveVideoUrl(primaryRaw) : resolveImageUrl(primaryRaw)].filter(Boolean),
    posterUrl: video ? resolveVideoPosterUrl(primaryRaw, data.thumbnailUrl) : resolveImageUrl(data.thumbnailUrl || primaryRaw),
    caption: data.caption || "",
    visibility: data.visibility || "PUBLIC",
    likesCount: Number(data.likesCount || 0),
    commentsCount: Number(data.commentsCount || 0),
    repostsCount: Number(data.repostsCount || 0),
    viewsCount: Number(data.viewsCount || 0),
    savesCount: Number(data.savesCount || 0),
    sharesCount: Number(data.sharesCount || 0),
    likedByUserIds: Array.isArray(data.likedByUserIds) ? data.likedByUserIds : [],
    musicTrack: data.musicTrack || "",
    musicTrackArtist: data.musicTrackArtist || "",
    musicTrackUrl: data.musicTrackUrl || "",
    locationName: data.locationName || data.location || "",
    lat: Number(data.lat || data.latitude || 0),
    lon: Number(data.lon || data.longitude || 0),
    videoWidth: vw,
    videoHeight: vh,
    aspectRatio: ar,
    isDeleted: Boolean(data.isDeleted),
    isArchived: Boolean(data.isArchived),
    isRemovedByAdmin: Boolean(data.isRemovedByAdmin),
    isExclusive: Boolean(data.isExclusive || data.isExclusiveContent || data.isPaidPost),
    exclusivePrice: Number(data.postUnlockPrice || data.exclusivePrice || data.premiumPrice || 0),
    filterId: data.filterId || "normal",
    filterIntensity: typeof data.filterIntensity === "number" ? data.filterIntensity : 1,
    isFilterBaked: Boolean(data.isFilterBaked),
    createdAtMillis: Number(data.createdAtMillis || 0) || toMillis(data.timestamp)
  };
}

export async function getUserProfile(uid, forceRefresh = false) {
  if (!uid) return null;
  if (!forceRefresh && userProfileCache.has(uid)) return userProfileCache.get(uid);
  try {
    const snap = await getDoc(doc(db, "users", uid));
    if (!snap.exists()) return null;
    const u = normalizeUserDoc(snap.id, snap.data());
    userProfileCache.set(uid, u);
    return u;
  } catch {
    return null;
  }
}

export async function enrichPostAuthors(posts) {
  const missingIds = Array.from(
    new Set(posts.map((p) => p.userId).filter((uid) => uid && !userProfileCache.has(uid)))
  );
  await Promise.all(missingIds.slice(0, 32).map((uid) => getUserProfile(uid)));
  return posts.map((p) => {
    const cached = userProfileCache.get(p.userId);
    if (!cached) return p;
    return {
      ...p,
      username: (p.username && p.username !== "socialindia" && p.username !== "User") ? p.username : cached.username,
      authorAvatar: p.authorAvatar || cached.avatarUrl,
      isUserVerified: p.isUserVerified || cached.isVerified,
      badgeUrl: p.badgeUrl || cached.verificationBadgeUrl
    };
  });
}

export function subscribeAuth(callback) {
  return onAuthStateChanged(auth, async (firebaseUser) => {
    if (!firebaseUser) {
      callback(null, null);
      return;
    }
    const profile = await getUserProfile(firebaseUser.uid, true);
    callback(firebaseUser, profile || normalizeUserDoc(firebaseUser.uid, {
      username: firebaseUser.displayName || firebaseUser.email?.split("@")[0] || "user",
      email: firebaseUser.email || "",
      avatarUrl: firebaseUser.photoURL || ""
    }));
  });
}

export async function checkUsernameAvailable(username) {
  const cleanUser = String(username || "").trim().replace(/[^a-zA-Z0-9._]/g, "").toLowerCase();
  if (cleanUser.length < 3) return { available: false, reason: "3+ characters required (letters, numbers, . or _)" };
  try {
    const unameDoc = await getDoc(doc(db, "usernames", cleanUser));
    if (unameDoc.exists()) return { available: false, reason: `@${cleanUser} is already taken` };
    const q1 = await getDocs(query(collection(db, "users"), where("normalizedUsername", "==", cleanUser), limit(1)));
    if (!q1.empty) return { available: false, reason: `@${cleanUser} is already taken` };
    const q2 = await getDocs(query(collection(db, "users"), where("username", "==", cleanUser), limit(1)));
    if (!q2.empty) return { available: false, reason: `@${cleanUser} is already taken` };
    return { available: true, normalized: cleanUser, reason: `@${cleanUser} is available!` };
  } catch {
    return { available: true, normalized: cleanUser, reason: `@${cleanUser}` };
  }
}

export async function loginWithEmailOrUsername(identifier, password) {
  const raw = String(identifier || "").trim();
  if (!raw || !password) throw new Error("Enter email/username and password.");
  let emailToUse = raw.toLowerCase();

  if (!raw.includes("@")) {
    const cleanUsername = raw.replace(/^@/, "").toLowerCase();
    let snap = await getDocs(query(collection(db, "users"), where("normalizedUsername", "==", cleanUsername), limit(1)));
    if (snap.empty) {
      snap = await getDocs(query(collection(db, "users"), where("username", "==", raw.replace(/^@/, "")), limit(1)));
    }
    if (snap.empty) {
      throw new Error("Username not found. Try signing in with your registered email address.");
    }
    const uEmail = snap.docs[0].data()?.email;
    if (!uEmail) {
      throw new Error("No email linked to this username. Sign in using your email address.");
    }
    emailToUse = uEmail.trim().toLowerCase();
  }

  return signInWithEmailAndPassword(auth, emailToUse, password);
}

export async function signUpAccount({ email, password, username, fullName }) {
  const cleanEmail = String(email || "").trim().toLowerCase();
  const cleanUser = String(username || "").trim().replace(/[^a-zA-Z0-9._]/g, "").toLowerCase();
  if (!cleanEmail || !password || cleanUser.length < 3) {
    throw new Error("Valid email, 3+ char username, and 6+ char password required.");
  }
  const avail = await checkUsernameAvailable(cleanUser);
  if (!avail.available) {
    throw new Error(avail.reason || "That username is already taken.");
  }

  const cred = await createUserWithEmailAndPassword(auth, cleanEmail, password);
  const uid = cred.user.uid;
  if (fullName) {
    try { await updateProfile(cred.user, { displayName: fullName }); } catch {}
  }

  const docPayload = {
    uid,
    id: uid,
    email: cleanEmail,
    username: cleanUser,
    normalizedUsername: cleanUser,
    name: fullName || cleanUser,
    displayName: fullName || cleanUser,
    profilePicUrl: "",
    avatarUrl: "",
    bio: "",
    coins: 0,
    walletBalance: 0,
    streakDay: 0,
    createdAt: Date.now(),
    followerCount: 0,
    followingCount: 0,
    isVerified: false,
    isAdmin: false,
    status: "online"
  };
  await setDoc(doc(db, "users", uid), docPayload, { merge: true });
  try {
    await setDoc(doc(db, "usernames", cleanUser), {
      userId: uid,
      username: cleanUser,
      normalizedUsername: cleanUser,
      createdAt: Date.now()
    });
  } catch {}
  userProfileCache.set(uid, normalizeUserDoc(uid, docPayload));
  return cred.user;
}

export async function loginWithGoogle() {
  try {
    const res = await signInWithPopup(auth, googleProvider);
    const u = res.user;
    const ref = doc(db, "users", u.uid);
    const snap = await getDoc(ref);
    if (!snap.exists()) {
      let baseUname = (u.email?.split("@")[0] || "user").replace(/[^a-zA-Z0-9._]/g, "").toLowerCase();
      if (baseUname.length < 3) baseUname = `user_${u.uid.slice(0, 5).toLowerCase()}`;
      let candidate = baseUname;
      const check = await checkUsernameAvailable(candidate);
      if (!check.available) {
        candidate = `${baseUname.slice(0, 18)}_${u.uid.slice(0, 4).toLowerCase()}`;
      }
      await setDoc(ref, {
        uid: u.uid,
        id: u.uid,
        email: u.email || "",
        username: candidate,
        normalizedUsername: candidate,
        name: u.displayName || candidate,
        displayName: u.displayName || candidate,
        profilePicUrl: u.photoURL || "",
        avatarUrl: u.photoURL || "",
        coins: 0,
        walletBalance: 0,
        createdAt: Date.now(),
        followerCount: 0,
        followingCount: 0,
        status: "online"
      }, { merge: true });
      try {
        await setDoc(doc(db, "usernames", candidate), {
          userId: u.uid,
          username: candidate,
          normalizedUsername: candidate,
          createdAt: Date.now()
        });
      } catch {}
    }
    return u;
  } catch (err) {
    if (err?.code === "auth/unauthorized-domain") {
      throw new Error(`Google Sign-In requires adding '${window.location.hostname}' in Firebase Console > Authentication > Authorized domains. Use Email & Password login right below!`);
    }
    throw err;
  }
}

export async function resetPassword(email) {
  return sendPasswordResetEmail(auth, String(email || "").trim().toLowerCase());
}

export async function logoutAccount() {
  return signOut(auth);
}

/**
 * Firestore security-rule compliant live feed subscription:
 * Queries PUBLIC & FOLLOWERS_ONLY posts (plus signed-in user's own posts), avoiding
 * permission_denied failures when PRIVATE posts exist in the collection.
 */
export function subscribePublicPosts(callback, maxItems = 60, currentUid = "") {
  let publicMap = new Map();
  let ownMap = new Map();

  async function emitMerged() {
    const merged = new Map([...publicMap, ...ownMap]);
    const list = Array.from(merged.values())
      .filter((p) => !p.isDeleted && !p.isArchived && !p.isRemovedByAdmin && p.mediaUrls.length > 0)
      .filter((p) => p.visibility !== "PRIVATE" || p.userId === currentUid)
      .sort((a, b) => b.createdAtMillis - a.createdAtMillis)
      .slice(0, maxItems);
    const enriched = await enrichPostAuthors(list);
    callback(enriched);
  }

  const publicQ = query(
    collection(db, "posts"),
    where("visibility", "in", ["PUBLIC", "FOLLOWERS_ONLY"]),
    limit(maxItems)
  );
  const unsubPublic = onSnapshot(
    publicQ,
    (snap) => {
      publicMap = new Map(snap.docs.map((d) => [d.id, normalizePostDoc(d.id, d.data())]));
      emitMerged();
    },
    async () => {
      try {
        const onlyPub = await getDocs(query(collection(db, "posts"), where("visibility", "==", "PUBLIC"), limit(maxItems)));
        publicMap = new Map(onlyPub.docs.map((d) => [d.id, normalizePostDoc(d.id, d.data())]));
        emitMerged();
      } catch {
        callback([]);
      }
    }
  );

  let unsubOwn = () => {};
  if (currentUid) {
    const ownQ = query(collection(db, "posts"), where("userId", "==", currentUid), limit(40));
    unsubOwn = onSnapshot(
      ownQ,
      (snap) => {
        ownMap = new Map(snap.docs.map((d) => [d.id, normalizePostDoc(d.id, d.data())]));
        emitMerged();
      },
      () => {}
    );
  }

  return () => {
    unsubPublic();
    unsubOwn();
  };
}

export function subscribeActiveStories(callback) {
  const q = query(collection(db, "stories"), limit(60));
  return onSnapshot(
    q,
    async (snap) => {
      const now = Date.now();
      const raw = snap.docs.map((d) => {
        const data = d.data();
        const rawUrl = data.mediaUrl || "";
        const expireMs = toMillis(data.expireAt) || Number(data.expiryTime || 0);
        return {
          id: d.id,
          userId: data.userId || "",
          mediaUrl: isVideoUrl(rawUrl) ? resolveVideoUrl(rawUrl) : resolveImageUrl(rawUrl),
          rawUrl,
          isVideo: isVideoUrl(rawUrl),
          posterUrl: resolveVideoPosterUrl(rawUrl, data.blurredThumbnailUrl),
          textOverlay: data.textOverlay || "",
          filterId: data.filterId || "normal",
          filterIntensity: typeof data.filterIntensity === "number" ? data.filterIntensity : 1,
          isFilterBaked: Boolean(data.isFilterBaked),
          isExclusive: Boolean(data.isExclusiveContent),
          viewCount: Number(data.viewCount || 0),
          viewers: Array.isArray(data.viewers) ? data.viewers : [],
          timestampMs: toMillis(data.timestamp),
          expireMs
        };
      }).filter((s) => !s.isDeleted && s.mediaUrl && (s.expireMs === 0 || s.expireMs > now));

      const uids = Array.from(new Set(raw.map((s) => s.userId).filter(Boolean)));
      await Promise.all(uids.map((uid) => getUserProfile(uid)));

      const grouped = new Map();
      for (const s of raw.sort((a, b) => a.timestampMs - b.timestampMs)) {
        const u = userProfileCache.get(s.userId) || normalizeUserDoc(s.userId, {});
        if (!grouped.has(s.userId)) {
          grouped.set(s.userId, { user: u, items: [] });
        }
        grouped.get(s.userId).items.push(s);
      }
      callback(Array.from(grouped.values()));
    },
    () => callback([])
  );
}

export async function markStoryViewed(storyId, uid) {
  if (!storyId || !uid) return;
  try {
    await updateDoc(doc(db, "stories", storyId), {
      viewers: arrayUnion(uid),
      viewCount: increment(1)
    });
  } catch {}
}

export async function fetchSuggestedUsers(excludeUid = "", maxCount = 30) {
  const snap = await getDocs(query(collection(db, "users"), limit(maxCount)));
  return snap.docs
    .map((d) => {
      const u = normalizeUserDoc(d.id, d.data());
      userProfileCache.set(d.id, u);
      return u;
    })
    .filter((u) => u.id && u.id !== excludeUid && !u.isDeactivated && !u.isBanned && u.username !== "User");
}

export async function searchUsersLive(term) {
  const qText = String(term || "").trim().toLowerCase().replace(/^@/, "");
  if (!qText) return [];
  const snap = await getDocs(query(collection(db, "users"), limit(80)));
  return snap.docs
    .map((d) => normalizeUserDoc(d.id, d.data()))
    .filter((u) =>
      !u.isDeactivated &&
      (u.username.toLowerCase().includes(qText) || u.displayName.toLowerCase().includes(qText))
    )
    .slice(0, 24);
}

export async function toggleLikePost(post, currentUid) {
  if (!currentUid) throw new Error("Login required to like posts.");
  const liked = post.likedByUserIds.includes(currentUid);
  const postRef = doc(db, "posts", post.id);
  const likeSubRef = doc(db, "posts", post.id, "likes", currentUid);

  if (liked) {
    await updateDoc(postRef, {
      likesCount: increment(-1),
      likedByUserIds: arrayRemove(currentUid)
    });
    try { await deleteDoc(likeSubRef); } catch {}
    return false;
  } else {
    await updateDoc(postRef, {
      likesCount: increment(1),
      likedByUserIds: arrayUnion(currentUid)
    });
    try { await setDoc(likeSubRef, { timestamp: serverTimestamp() }); } catch {}
    if (post.userId && post.userId !== currentUid) {
      const me = await getUserProfile(currentUid);
      try {
        await addDoc(collection(db, "users", post.userId, "notifications"), {
          type: "LIKE",
          actorId: currentUid,
          actorUsername: me?.username || "user",
          actorAvatar: me?.avatarUrl || "",
          postId: post.id,
          postThumbnail: post.posterUrl || "",
          content: "liked your post.",
          isRead: false,
          timestamp: serverTimestamp()
        });
      } catch {}
    }
    return true;
  }
}

export async function deleteOwnPost(postId) {
  if (!postId) return;
  await updateDoc(doc(db, "posts", postId), { isDeleted: true });
}

export async function fetchSavedPostIds(uid) {
  if (!uid) return new Set();
  try {
    const snap = await getDocs(collection(db, "users", uid, "savedPosts"));
    return new Set(snap.docs.map((d) => d.id));
  } catch {
    return new Set();
  }
}

export async function toggleSavePost(post, currentUid, currentlySaved) {
  if (!currentUid) throw new Error("Login required to save posts.");
  const saveRef = doc(db, "users", currentUid, "savedPosts", post.id);
  if (currentlySaved) {
    await deleteDoc(saveRef);
    return false;
  } else {
    await setDoc(saveRef, {
      postId: post.id,
      savedAt: serverTimestamp()
    });
    return true;
  }
}

export function subscribePostComments(postId, callback) {
  const q = query(collection(db, "posts", postId, "comments"), limit(80));
  return onSnapshot(
    q,
    (snap) => {
      const list = snap.docs
        .map((d) => {
          const data = d.data();
          return {
            id: d.id,
            userId: data.userId || "",
            username: data.username || "user",
            avatarUrl: resolveImageUrl(data.avatarUrl || ""),
            isVerified: Boolean(data.isVerified),
            text: data.text || "",
            timestampMs: toMillis(data.timestamp)
          };
        })
        .sort((a, b) => a.timestampMs - b.timestampMs);
      callback(list);
    },
    () => callback([])
  );
}

export async function addPostComment(post, currentUid, text) {
  if (!currentUid) throw new Error("Login required to comment.");
  const clean = String(text || "").trim().slice(0, 500);
  if (!clean) return;
  const me = await getUserProfile(currentUid);
  const cid = crypto.randomUUID ? crypto.randomUUID() : `c_${Date.now()}`;
  await setDoc(doc(db, "posts", post.id, "comments", cid), {
    id: cid,
    videoId: post.id,
    userId: currentUid,
    text: clean,
    username: me?.username || "user",
    avatarUrl: me?.avatarUrl || "",
    isVerified: Boolean(me?.isVerified),
    verificationBadgeUrl: me?.verificationBadgeUrl || "",
    timestamp: serverTimestamp(),
    likedBy: [],
    type: "TEXT"
  });
  try {
    await updateDoc(doc(db, "posts", post.id), { commentsCount: increment(1) });
  } catch {}
  if (post.userId && post.userId !== currentUid) {
    try {
      await addDoc(collection(db, "users", post.userId, "notifications"), {
        type: "COMMENT",
        actorId: currentUid,
        actorUsername: me?.username || "user",
        actorAvatar: me?.avatarUrl || "",
        postId: post.id,
        content: `commented: ${clean}`,
        isRead: false,
        timestamp: serverTimestamp()
      });
    } catch {}
  }
}

export async function fetchFollowingSet(uid) {
  if (!uid) return new Set();
  try {
    const snap = await getDocs(query(collection(db, "follows"), where("followerId", "==", uid)));
    return new Set(snap.docs.map((d) => d.data().followingId).filter(Boolean));
  } catch {
    return new Set();
  }
}

export async function toggleFollowUser(targetUid, currentUid, isCurrentlyFollowing) {
  if (!currentUid) throw new Error("Login required to follow users.");
  if (targetUid === currentUid) return false;
  const followId = `${currentUid}_${targetUid}`;
  const followRef = doc(db, "follows", followId);

  if (isCurrentlyFollowing) {
    await deleteDoc(followRef);
    try { await deleteDoc(doc(db, "users", targetUid, "followers", currentUid)); } catch {}
    try { await deleteDoc(doc(db, "users", currentUid, "following", targetUid)); } catch {}
    try { await updateDoc(doc(db, "users", targetUid), { followerCount: increment(-1) }); } catch {}
    try { await updateDoc(doc(db, "users", currentUid), { followingCount: increment(-1) }); } catch {}
    userProfileCache.delete(targetUid);
    userProfileCache.delete(currentUid);
    return false;
  } else {
    await setDoc(followRef, {
      followerId: currentUid,
      followingId: targetUid,
      createdAt: Date.now()
    });
    try { await setDoc(doc(db, "users", targetUid, "followers", currentUid), { timestamp: serverTimestamp() }); } catch {}
    try { await setDoc(doc(db, "users", currentUid, "following", targetUid), { timestamp: serverTimestamp() }); } catch {}
    try { await updateDoc(doc(db, "users", targetUid), { followerCount: increment(1) }); } catch {}
    try { await updateDoc(doc(db, "users", currentUid), { followingCount: increment(1) }); } catch {}
    const me = await getUserProfile(currentUid);
    try {
      await setDoc(doc(db, "users", targetUid, "notifications", `follow_${currentUid}_${targetUid}`), {
        type: "FOLLOW",
        actorId: currentUid,
        actorUsername: me?.username || "user",
        actorAvatar: me?.avatarUrl || "",
        content: "started following you.",
        isRead: false,
        timestamp: serverTimestamp()
      });
    } catch {}
    userProfileCache.delete(targetUid);
    userProfileCache.delete(currentUid);
    return true;
  }
}

export function subscribeNotifications(uid, callback) {
  if (!uid) {
    callback([]);
    return () => {};
  }
  const q = query(collection(db, "users", uid, "notifications"), limit(60));
  return onSnapshot(
    q,
    (snap) => {
      const list = snap.docs
        .map((d) => {
          const data = d.data();
          return {
            id: d.id,
            type: data.type || "INFO",
            actorId: data.actorId || data.senderId || "",
            actorUsername: data.actorUsername || data.senderName || "user",
            actorAvatar: resolveImageUrl(data.actorAvatar || data.senderProfilePic || ""),
            content: data.content || data.message || "",
            postId: data.postId || "",
            thumb: resolveImageUrl(data.mediaThumbnail || data.postThumbnail || ""),
            isRead: Boolean(data.isRead),
            timestampMs: toMillis(data.timestamp)
          };
        })
        .sort((a, b) => b.timestampMs - a.timestampMs);
      callback(list);
    },
    () => callback([])
  );
}

export async function markAllNotificationsRead(uid, notifs) {
  if (!uid || !notifs?.length) return;
  const unread = notifs.filter((n) => !n.isRead && n.id).slice(0, 20);
  await Promise.all(unread.map((n) => updateDoc(doc(db, "users", uid, "notifications", n.id), { isRead: true }).catch(() => {})));
}

export function subscribeAllChats(currentUid, callback) {
  if (!currentUid) {
    callback([]);
    return () => {};
  }
  const q = query(collection(db, "chats"), limit(300));
  return onSnapshot(
    q,
    (snap) => {
      const list = snap.docs
        .map((d) => {
          const data = d.data();
          const sId = data.senderId || "";
          const rId = data.receiverId || "";
          if (sId !== currentUid && rId !== currentUid) return null;
          if (Array.isArray(data.deletedFor) && data.deletedFor.includes(currentUid)) return null;
          return {
            id: d.id,
            senderId: sId,
            receiverId: rId,
            senderUsername: data.senderUsername || "User",
            message: data.message || "",
            mediaType: data.mediaType || null,
            mediaUrl: data.mediaUrl ? (data.mediaType === "video" ? resolveVideoUrl(data.mediaUrl) : resolveImageUrl(data.mediaUrl)) : null,
            status: data.status || "sent",
            timestampMs: toMillis(data.timestamp)
          };
        })
        .filter(Boolean)
        .sort((a, b) => a.timestampMs - b.timestampMs);
      callback(list);
    },
    () => callback([])
  );
}

export async function sendChatMessage(senderId, receiverId, text) {
  if (!senderId || !receiverId) throw new Error("Sign in to send messages.");
  const clean = String(text || "").trim();
  if (!clean) return;
  const me = await getUserProfile(senderId);
  await addDoc(collection(db, "chats"), {
    senderId,
    receiverId,
    senderUsername: me?.username || "User",
    message: clean,
    mediaType: "text",
    status: "sent",
    timestamp: serverTimestamp()
  });
  if (senderId !== receiverId) {
    try {
      await addDoc(collection(db, "users", receiverId, "notifications"), {
        type: "chat_message",
        actorId: senderId,
        senderId,
        actorUsername: me?.username || "User",
        senderName: me?.username || "User",
        actorAvatar: me?.avatarUrl || "",
        senderProfilePic: me?.avatarUrl || "",
        message: clean,
        content: clean,
        chatUserId: senderId,
        mediaType: "text",
        isRead: false,
        timestamp: serverTimestamp()
      });
    } catch {}
  }
}

/**
 * Reliable browser media uploader: Firebase Storage first, then public CORS-friendly CDNs
 * (tmpfiles.org / uguu.se) so Desktop & Mobile Web uploads never stall.
 */
export async function uploadMediaBlob(fileBlob, folderPath = "posts/web", isVideo = false, onProgress = () => {}) {
  const ext = isVideo ? "mp4" : "jpg";
  const fileName = `${Date.now()}.${ext}`;
  const path = `${folderPath}/${fileName}`;
  try {
    const ref = storageRef(storage, path);
    const url = await new Promise((resolve, reject) => {
      const task = uploadBytesResumable(ref, fileBlob, {
        contentType: fileBlob.type || (isVideo ? "video/mp4" : "image/jpeg")
      });
      const timer = setTimeout(() => reject(new Error("Storage timeout")), 15000);
      task.on(
        "state_changed",
        (snap) => {
          const pct = snap.totalBytes ? Math.round((snap.bytesTransferred / snap.totalBytes) * 100) : 0;
          onProgress(pct);
        },
        (err) => { clearTimeout(timer); reject(err); },
        async () => {
          clearTimeout(timer);
          try { resolve(await getDownloadURL(task.snapshot.ref)); } catch (e) { reject(e); }
        }
      );
    });
    if (url) return url;
  } catch {}

  // Fallback Tier 1: tmpfiles.org
  try {
    onProgress(65);
    const fd = new FormData();
    fd.append("file", fileBlob, fileName);
    const res = await fetch("https://tmpfiles.org/api/v1/upload", { method: "POST", body: fd });
    if (res.ok) {
      const json = await res.json();
      const pageUrl = json?.data?.url;
      if (pageUrl) {
        onProgress(100);
        return pageUrl.replace("https://tmpfiles.org/", "https://tmpfiles.org/dl/");
      }
    }
  } catch {}

  // Fallback Tier 2: uguu.se
  try {
    onProgress(82);
    const fd = new FormData();
    fd.append("files[]", fileBlob, fileName);
    const res = await fetch("https://uguu.se/upload.php", { method: "POST", body: fd });
    if (res.ok) {
      const json = await res.json();
      const url = json?.files?.[0]?.url;
      if (url) {
        onProgress(100);
        return url;
      }
    }
  } catch {}

  throw new Error("Could not upload media. Please check internet connection or try a smaller file.");
}

export async function uploadMediaAndCreatePost({
  currentUid,
  fileBlob,
  isVideo,
  caption,
  filterId,
  filterIntensity,
  isFilterBaked,
  publishAsStory,
  visibility = "PUBLIC",
  musicTrack = "",
  musicTrackArtist = "",
  locationName = "",
  mediaWidth = 0,
  mediaHeight = 0,
  aspectRatio = 0,
  onProgress = () => {}
}) {
  if (!currentUid) throw new Error("Sign in first to create posts or stories.");
  const me = await getUserProfile(currentUid);
  const folder = publishAsStory ? `stories/${currentUid}` : `posts/${currentUid}`;
  const { uploadMediaSecureDriveOrStorage } = await import("./api-ext.js");
  const downloadUrl = await uploadMediaSecureDriveOrStorage(fileBlob, folder, isVideo, onProgress);

  if (publishAsStory) {
    const storyId = crypto.randomUUID ? crypto.randomUUID() : `st_${Date.now()}`;
    const nowMs = Date.now();
    await setDoc(doc(db, "stories", storyId), {
      id: storyId,
      userId: currentUid,
      mediaUrl: downloadUrl,
      textOverlay: caption || "",
      musicTrack,
      musicTrackArtist,
      filterId: filterId || "normal",
      filterIntensity: filterIntensity ?? 1,
      isFilterBaked: Boolean(isFilterBaked),
      viewers: [],
      viewCount: 0,
      likesCount: 0,
      commentsCount: 0,
      expireAt: new Date(nowMs + 24 * 60 * 60 * 1000),
      expiryTime: nowMs + 24 * 60 * 60 * 1000,
      timestamp: serverTimestamp()
    });
    try {
      await rtdbSet(rtdbRef(rtdb, `storyIndex/${currentUid}`), {
        latestStoryAt: nowMs,
        activeCount: 1,
        closeFriendsOnly: false
      });
    } catch {}
    return { kind: "story", id: storyId };
  }

  const finalRatio = aspectRatio || (mediaWidth > 0 && mediaHeight > 0 ? mediaWidth / mediaHeight : 0);
  const postId = crypto.randomUUID ? crypto.randomUUID() : `post_${Date.now()}`;
  await setDoc(doc(db, "posts", postId), {
    id: postId,
    userId: currentUid,
    username: me?.username || "user",
    userAvatarUrl: me?.avatarUrl || "",
    userProfilePic: me?.avatarUrl || "",
    userDisplayName: me?.displayName || me?.username || "User",
    isUserVerified: Boolean(me?.isVerified),
    userVerificationBadgeUrl: me?.verificationBadgeUrl || "",
    postUrl: downloadUrl,
    thumbnailUrl: isVideo ? "" : downloadUrl,
    postUrls: [downloadUrl],
    mediaType: isVideo ? "video" : "image",
    caption: String(caption || "").trim(),
    visibility,
    musicTrack: String(musicTrack || "").trim(),
    musicTrackArtist: String(musicTrackArtist || "").trim(),
    locationName: String(locationName || "").trim(),
    videoWidth: Number(mediaWidth || 0),
    videoHeight: Number(mediaHeight || 0),
    aspectRatio: Number(finalRatio || 0),
    isDeleted: false,
    isArchived: false,
    isRemovedByAdmin: false,
    likesCount: 0,
    commentsCount: 0,
    repostsCount: 0,
    viewsCount: 0,
    savesCount: 0,
    sharesCount: 0,
    likedByUserIds: [],
    createdAtMillis: Date.now(),
    timestamp: serverTimestamp(),
    filterId: filterId || "normal",
    filterIntensity: filterIntensity ?? 1,
    isFilterBaked: Boolean(isFilterBaked)
  });
  return { kind: "post", id: postId };
}

export async function updateMyProfile(uid, { displayName, bio, websiteUrl, avatarUrl }) {
  if (!uid) return;
  const updates = {
    name: String(displayName || "").trim(),
    displayName: String(displayName || "").trim(),
    bio: String(bio || "").trim(),
    websiteUrl: String(websiteUrl || "").trim()
  };
  if (avatarUrl) {
    updates.profilePicUrl = avatarUrl;
    updates.avatarUrl = avatarUrl;
  }
  await updateDoc(doc(db, "users", uid), updates);
  userProfileCache.delete(uid);
}

export function subscribeMyWallet(uid, callback) {
  if (!uid) {
    callback({ coins: 0, walletBalance: 0, streakDay: 0, lastCheckInDate: "", walletLocked: false, walletLockReason: "", withdrawals: [] });
    return () => {};
  }
  let stateObj = { coins: 0, walletBalance: 0, streakDay: 0, lastCheckInDate: "", walletLocked: false, walletLockReason: "", withdrawals: [] };
  const unsubUser = onSnapshot(doc(db, "users", uid), (snap) => {
    if (snap.exists()) {
      const d = snap.data();
      stateObj = {
        ...stateObj,
        coins: Number(d.coins || 0),
        walletBalance: Number(d.walletBalance || 0),
        streakDay: Number(d.streakDay || 0),
        lastCheckInDate: d.lastCheckInDate || "",
        walletLocked: Boolean(d.walletLocked),
        walletLockReason: String(d.walletLockReason || "")
      };
      callback(stateObj);
    }
  });
  const unsubWallet = onSnapshot(doc(db, "wallets", uid), (snap) => {
    if (snap.exists()) {
      const w = snap.data();
      stateObj = {
        ...stateObj,
        walletBalance: w.availableBalance !== undefined ? Number(w.availableBalance || 0) : stateObj.walletBalance,
        coins: w.coinsBalance !== undefined ? Number(w.coinsBalance || 0) : stateObj.coins,
        walletLocked: w.walletLocked !== undefined ? Boolean(w.walletLocked) : stateObj.walletLocked,
        walletLockReason: w.walletLockReason ? String(w.walletLockReason) : stateObj.walletLockReason
      };
      callback(stateObj);
    }
  }, () => {});
  const unsubW = onSnapshot(
    query(collection(db, "withdrawals"), where("userId", "==", uid), limit(20)),
    (snap) => {
      const rows = snap.docs
        .map((d) => ({ id: d.id, ...d.data() }))
        .sort((a, b) => Number(b.timestamp || 0) - Number(a.timestamp || 0));
      stateObj = { ...stateObj, withdrawals: rows };
      callback(stateObj);
    },
    () => {}
  );
  return () => {
    unsubUser();
    unsubWallet();
    unsubW();
  };
}

async function callSecureServerFunction(fnName, data = {}) {
  const user = auth.currentUser;
  if (!user) throw new Error("Sign in required.");
  const token = await user.getIdToken(false);
  const resp = await fetch(`${FUNCTIONS_US_CENTRAL}/${fnName}`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      Authorization: `Bearer ${token}`
    },
    body: JSON.stringify({ data })
  });
  const text = await resp.text();
  let json = {};
  try { json = JSON.parse(text); } catch {}
  if (!resp.ok) {
    throw new Error(json?.error?.message || `Server endpoint error (${resp.status})`);
  }
  return json.result ?? json.data ?? json;
}

export async function claimDailyCheckInWeb(uid) {
  if (!uid) throw new Error("Sign in required.");
  const res = await callSecureServerFunction("claimDailyCheckIn", {});
  userProfileCache.delete(uid);
  return { day: Number(res?.day || 1), coins: Number(res?.coins || 0) };
}

export async function submitWithdrawalWeb(uid, { amount, upiId, holderName }) {
  if (!uid) throw new Error("Sign in required.");
  const amt = Number(amount || 0);
  const cleanUpi = String(upiId || "").trim();
  if (!Number.isFinite(amt) || amt < 100) throw new Error("Minimum withdrawal is ₹100.");
  if (!cleanUpi.includes("@")) throw new Error("Enter a valid UPI ID (e.g. name@upi).");

  const txnId = `WDR_WEB_${uid}_${Date.now()}`;
  await callSecureServerFunction("requestWithdrawal", {
    amount: amt,
    payoutMethod: "UPI",
    upiId: cleanUpi,
    accountHolderName: String(holderName || "").trim(),
    transactionId: txnId
  });
  userProfileCache.delete(uid);
  return amt;
}

/**
 * Fetches live APK release info from GitHub Releases + Firestore `app_config/update_info`
 * including persistent `popupBannerUrl`.
 */
export async function fetchLatestApkRelease() {
  let result = {
    versionName: "12.0.0",
    versionCode: 124,
    fileSizeMb: 92.12,
    releaseDate: "2026-12-10",
    apkName: "SocialIndia-v12.0.0-code124.apk",
    downloadUrl: `https://github.com/${GITHUB_REPO}/releases/download/v12.0.0-c124-b60/SocialIndia-v12.0.0-code124.apk`,
    releasePageUrl: GITHUB_RELEASES_PAGE,
    notes: "• Fixed selected songs playback on Video Posts & Reels with high music volume + original video audio\n• Fixed 3D World Map black screen with live globe underlay & Google/Esri Leaflet fallback\n• New 2027 White-Theme Opening Animation + 1 Lakh Users Jan 1 Creator Bonus Pop-up\n• Boosted Refer & Earn Coins with official GitHub APK download links",
    tagName: "v12.0.0-c124-b60",
    popupBannerUrl: "",
    source: "fallback"
  };

  let firebaseBannerUrl = "";
  let firebaseCfg = null;
  try {
    const cfg = await getDoc(doc(db, "app_config", "update_info"));
    if (cfg.exists()) {
      firebaseCfg = cfg.data();
      firebaseBannerUrl = resolveImageUrl(firebaseCfg.popupBannerUrl || "");
      result.popupBannerUrl = firebaseBannerUrl;
    }
  } catch {}

  try {
    const resp = await fetch(GITHUB_RELEASES_API, {
      headers: { Accept: "application/vnd.github+json" },
      cache: "no-store"
    });
    if (resp.ok) {
      const json = await resp.json();
      const assets = Array.isArray(json.assets) ? json.assets : [];
      const apkAsset = assets.find((a) => String(a.name || "").toLowerCase().endsWith(".apk"));
      const manifestAsset = assets.find((a) => String(a.name || "").toLowerCase() === "update-manifest.json");

      const ghResult = { ...result, source: "github", popupBannerUrl: firebaseBannerUrl };
      if (apkAsset?.browser_download_url) {
        ghResult.downloadUrl = apkAsset.browser_download_url;
        ghResult.apkName = apkAsset.name;
        ghResult.fileSizeMb = Math.round(((apkAsset.size || 0) / (1024 * 1024)) * 100) / 100;
      }
      ghResult.releasePageUrl = json.html_url || GITHUB_RELEASES_PAGE;
      ghResult.tagName = json.tag_name || ghResult.tagName;
      if (json.published_at) ghResult.releaseDate = String(json.published_at).slice(0, 10);

      const tagMatch = String(json.tag_name || "").match(/v?(\d+\.\d+\.\d+)(?:-c(\d+))?/i);
      if (tagMatch) {
        ghResult.versionName = tagMatch[1];
        if (tagMatch[2]) ghResult.versionCode = Number(tagMatch[2]);
      }

      if (json.body) {
        const cleanedNotes = String(json.body)
          .replace(/\r/g, "")
          .split("\n")
          .filter((l) => !l.toLowerCase().includes("download **"))
          .slice(0, 6)
          .join("\n")
          .trim();
        if (cleanedNotes) ghResult.notes = cleanedNotes;
      }

      if (Number(ghResult.versionCode || 0) >= Number(result.versionCode || 0)) {
        result = ghResult;
      }
    }
  } catch {}

  if (firebaseCfg && Number(firebaseCfg.versionCode || 0) > Number(result.versionCode || 0)) {
    result.versionName = firebaseCfg.versionName || result.versionName;
    result.versionCode = Number(firebaseCfg.versionCode || result.versionCode);
    result.fileSizeMb = Number(firebaseCfg.fileSizeMb || result.fileSizeMb);
    result.releaseDate = firebaseCfg.releaseDate || result.releaseDate;
    result.downloadUrl = firebaseCfg.url || result.downloadUrl;
    result.releasePageUrl = firebaseCfg.githubHtmlUrl || result.releasePageUrl;
    result.notes = firebaseCfg.notes || result.notes;
    result.popupBannerUrl = firebaseBannerUrl;
    result.source = "firestore";
  }

  return result;
}
