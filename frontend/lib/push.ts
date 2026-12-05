/** Web Push helpers shared by the account settings and logout. */

/** This browser's push subscription, or null when unsupported / not subscribed. */
export async function currentPushSubscription(): Promise<PushSubscription | null> {
  if (typeof navigator === "undefined" || !("serviceWorker" in navigator) || !("PushManager" in window)) return null;
  const reg = await navigator.serviceWorker.getRegistration("/");
  return reg ? reg.pushManager.getSubscription() : null;
}

/** Request body for POST /me/push-subscriptions. */
export function subscriptionBody(sub: PushSubscription) {
  const json = sub.toJSON();
  return { endpoint: json.endpoint, keys: { p256dh: json.keys?.p256dh, auth: json.keys?.auth } };
}

export function subscriptionPath(sub: PushSubscription) {
  return `/me/push-subscriptions?endpoint=${encodeURIComponent(sub.endpoint)}`;
}
