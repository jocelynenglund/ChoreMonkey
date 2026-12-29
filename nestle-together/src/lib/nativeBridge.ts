/**
 * The bridge to the ChoreMonkey Android app (android/ in this repo), for its home-screen widget.
 * The app injects `window.ChoreMonkeyApp` into this site only; in a browser there is none and
 * nothing happens. Only who is signed in is passed on, never a PIN.
 */
interface Session {
  isAuthenticated: boolean;
  currentHouseholdId: string | null;
  currentMemberId: string | null;
}

interface NativeApp {
  postMessage(message: string): void;
}

interface SessionStore {
  getState(): Session;
  subscribe(listener: (state: Session) => void): () => void;
}

declare global {
  interface Window {
    ChoreMonkeyApp?: NativeApp;
  }
}

export function sessionMessage(state: Session): string {
  const { isAuthenticated, currentHouseholdId: householdId, currentMemberId: memberId } = state;
  return JSON.stringify(
    isAuthenticated && householdId && memberId
      ? { signedIn: true, householdId, memberId }
      : { signedIn: false },
  );
}

/** Posts the session once now and again whenever it changes. */
export function connectNativeApp(store: SessionStore, app: NativeApp | undefined = window.ChoreMonkeyApp): void {
  if (!app) return;
  let last = '';
  const post = (state: Session) => {
    const message = sessionMessage(state);
    if (message === last) return;
    last = message;
    app.postMessage(message);
  };
  post(store.getState());
  store.subscribe(post);
}
