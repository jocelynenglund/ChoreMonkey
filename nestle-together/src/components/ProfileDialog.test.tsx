import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { ProfileDialog } from './ProfileDialog';

const show = (onOpenChange = vi.fn()) =>
  render(
    <ProfileDialog open onOpenChange={onOpenChange} householdId="h" memberId="m" currentNickname="Juno" avatarColor="#000" />,
  );

describe('Reminders in the profile dialog', () => {
  afterEach(() => { cleanup(); delete window.ChoreMonkeyReminders; });

  it('is not there in a browser, or in an app that has no reminders', () => {
    show();
    expect(screen.queryByRole('button', { name: 'Reminders' })).toBeNull();
  });

  it('opens the app\'s reminder settings and closes the dialog', () => {
    const postMessage = vi.fn();
    window.ChoreMonkeyReminders = { postMessage };
    const onOpenChange = vi.fn();
    show(onOpenChange);
    fireEvent.click(screen.getByRole('button', { name: 'Reminders' }));
    expect(postMessage).toHaveBeenCalledWith('open');
    expect(onOpenChange).toHaveBeenCalledWith(false);
  });
});
