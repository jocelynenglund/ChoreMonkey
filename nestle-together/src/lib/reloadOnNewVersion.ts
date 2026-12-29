/**
 * After a deploy the service worker still serves its old copy to the first visit; the new worker then
 * takes over behind the page. Without a reload the old site stays until the next visit.
 */
export interface Env {
  worker: Pick<ServiceWorkerContainer, 'controller' | 'addEventListener'> | undefined;
  reload: () => void;
  memory: Pick<Storage, 'getItem' | 'setItem'>;
}

const LAST = 'reloadedForNewVersion';
/** Two reloads closer together than this would be a loop. */
const APART_MS = 60_000;
const RETRY_MS = 1_000;

const TYPING = 'textarea, [contenteditable]:not([contenteditable="false"]), ' +
  'input:not([type="button"]):not([type="submit"]):not([type="checkbox"]):not([type="radio"]):not([type="range"])';
const DIALOG = '[role="dialog"], [role="alertdialog"], dialog[open]';

/** Somebody would lose something: they are typing, or have a dialog open. */
function busy(): boolean {
  return document.activeElement?.matches(TYPING) === true || document.querySelector(DIALOG) !== null;
}

export function reloadOnNewVersion(env: Partial<Env> = {}): void {
  const {
    worker = 'worker' in env ? undefined : navigator.serviceWorker,
    reload = () => window.location.reload(),
    memory = window.sessionStorage,
  } = env;
  if (!worker) return;

  // With no controller, this is a first install: the page already is the newest.
  let controlled = !!worker.controller;
  let waiting = false;

  const whenFree = () => {
    if (busy()) {
      setTimeout(whenFree, RETRY_MS);
      return;
    }
    if (Date.now() - Number(memory.getItem(LAST) ?? 0) < APART_MS) return;
    memory.setItem(LAST, String(Date.now()));
    reload();
  };

  worker.addEventListener('controllerchange', () => {
    const replaced = controlled;
    controlled = true;
    if (!replaced || waiting) return;
    waiting = true;
    whenFree();
  });
}
