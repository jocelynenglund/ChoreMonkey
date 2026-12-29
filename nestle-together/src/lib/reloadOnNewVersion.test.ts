import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { reloadOnNewVersion } from './reloadOnNewVersion';

/** A service worker container as far as this needs one. */
function container(controlled: boolean) {
  let listener = () => {};
  return {
    controller: controlled ? ({} as ServiceWorker) : null,
    addEventListener: (_type: string, heard: () => void) => { listener = heard; },
    takeOver: () => listener(),
  };
}

describe('reloading when a new version takes over', () => {
  const reload = vi.fn();
  beforeEach(() => { vi.useFakeTimers(); reload.mockReset(); sessionStorage.clear(); });
  afterEach(() => { vi.useRealTimers(); document.body.innerHTML = ''; });

  const start = (worker: ReturnType<typeof container>) =>
    reloadOnNewVersion({ worker: worker as never, reload, memory: sessionStorage });

  it('reloads once when a new worker takes over from an earlier one', () => {
    const worker = container(true);
    start(worker);
    worker.takeOver();
    worker.takeOver();
    vi.advanceTimersByTime(10_000);
    expect(reload).toHaveBeenCalledTimes(1);
  });

  it('does not reload on a first install, but does on the version after it', () => {
    const worker = container(false);
    start(worker);
    worker.takeOver();
    expect(reload).not.toHaveBeenCalled();
    worker.takeOver();
    expect(reload).toHaveBeenCalledTimes(1);
  });

  it('does not reload again straight after reloading', () => {
    const first = container(true);
    start(first);
    first.takeOver();
    const second = container(true);
    start(second);
    second.takeOver();
    vi.advanceTimersByTime(10_000);
    expect(reload).toHaveBeenCalledTimes(1);
  });

  it.each([
    ['a text field', '<input type="text">'],
    ['a PIN field', '<input type="password">'],
    ['a text area', '<textarea></textarea>'],
    ['editable text', '<div contenteditable="true" tabindex="0"></div>'],
  ])('waits while somebody is in %s', (_name, html) => {
    document.body.innerHTML = html;
    (document.body.firstElementChild as HTMLElement).focus();
    const worker = container(true);
    start(worker);
    worker.takeOver();
    vi.advanceTimersByTime(10_000);
    expect(reload).not.toHaveBeenCalled();
    (document.activeElement as HTMLElement).blur();
    vi.advanceTimersByTime(2_000);
    expect(reload).toHaveBeenCalledTimes(1);
  });

  it.each(['<div role="dialog"></div>', '<div role="alertdialog"></div>', '<dialog open></dialog>'])(
    'waits while %s is open',
    (html) => {
      document.body.innerHTML = html;
      const worker = container(true);
      start(worker);
      worker.takeOver();
      vi.advanceTimersByTime(10_000);
      expect(reload).not.toHaveBeenCalled();
      document.body.innerHTML = '';
      vi.advanceTimersByTime(2_000);
      expect(reload).toHaveBeenCalledTimes(1);
    },
  );

  it('does not mind a focused button or checkbox', () => {
    document.body.innerHTML = '<input type="checkbox">';
    (document.body.firstElementChild as HTMLElement).focus();
    const worker = container(true);
    start(worker);
    worker.takeOver();
    expect(reload).toHaveBeenCalledTimes(1);
  });

  it('does nothing without service workers', () => {
    expect(() => reloadOnNewVersion({ worker: undefined, reload, memory: sessionStorage })).not.toThrow();
  });
});
