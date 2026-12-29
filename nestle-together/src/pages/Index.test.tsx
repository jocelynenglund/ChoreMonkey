import { describe, it, expect, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import Index from './Index';
import { useAppStore } from '@/features/store';

// The installed app always opens at "/" (manifest start_url). A device that already joined a household
// must land in it, not on "Create or join a household".
function open(entry: string | { pathname: string; state: unknown } = '/') {
  return render(
    <MemoryRouter initialEntries={[entry]}>
      <Routes>
        <Route path="/" element={<Index />} />
        <Route path="/household/:id" element={<p>dashboard</p>} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('home page', () => {
  beforeEach(() => useAppStore.setState({ currentHouseholdId: null, currentMemberId: null, isAuthenticated: false }));

  it('goes straight to the household this device joined', () => {
    useAppStore.setState({ currentHouseholdId: 'h1', currentMemberId: 'm1', isAuthenticated: true });
    open();
    expect(screen.getByText('dashboard')).toBeTruthy();
  });

  it('shows create or join to a device that has not joined', () => {
    open();
    expect(screen.queryByText('dashboard')).toBeNull();
    expect(screen.getByRole('heading', { name: /Payday is/ })).toBeTruthy();
  });

  it('stays when the household could not be opened, so the two pages never bounce', () => {
    useAppStore.setState({ currentHouseholdId: 'gone', currentMemberId: 'm1', isAuthenticated: true });
    open({ pathname: '/', state: { stay: true } });
    expect(screen.queryByText('dashboard')).toBeNull();
    expect(screen.getByRole('heading', { name: /Payday is/ })).toBeTruthy();
  });
});
