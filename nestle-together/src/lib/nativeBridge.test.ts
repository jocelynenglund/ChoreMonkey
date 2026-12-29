import { describe, expect, it, vi } from 'vitest';
import { connectNativeApp, sessionMessage } from './nativeBridge';

const signedIn = { isAuthenticated: true, currentHouseholdId: 'h-1', currentMemberId: 'm-1' };
const signedOut = { isAuthenticated: false, currentHouseholdId: null, currentMemberId: null };

function fakeStore(initial: Record<string, unknown>) {
  let state = initial;
  const listeners = new Set<(s: typeof state) => void>();
  return {
    getState: () => state,
    subscribe: (l: (s: typeof state) => void) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    set(next: Record<string, unknown>) {
      state = { ...state, ...next };
      listeners.forEach((l) => l(state));
    },
  };
}

describe('the bridge to the Android app', () => {
  it('sends household, member and signed-in state, and nothing else', () => {
    const message = sessionMessage({ ...signedIn, currentPinCode: '1234', isAdmin: true } as never);

    expect(JSON.parse(message)).toEqual({ signedIn: true, householdId: 'h-1', memberId: 'm-1' });
  });

  it('is signed out without a member', () => {
    expect(JSON.parse(sessionMessage({ ...signedIn, currentMemberId: null }))).toEqual({ signedIn: false });
  });

  it('posts on load and when the session changes, not for other changes', () => {
    const store = fakeStore(signedOut);
    const postMessage = vi.fn();

    connectNativeApp(store as never, { postMessage });
    store.set({ members: ['x'] });
    store.set(signedIn);
    store.set({ members: ['y'] });
    store.set(signedOut);

    expect(postMessage.mock.calls.map(([m]) => JSON.parse(m))).toEqual([
      { signedIn: false },
      { signedIn: true, householdId: 'h-1', memberId: 'm-1' },
      { signedIn: false },
    ]);
  });

  it('does nothing in a browser', () => {
    const store = fakeStore(signedIn);
    const subscribe = vi.spyOn(store, 'subscribe');

    connectNativeApp(store as never, undefined);

    expect(subscribe).not.toHaveBeenCalled();
  });
});
