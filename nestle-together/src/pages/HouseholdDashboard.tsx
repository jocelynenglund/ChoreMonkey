import { useState } from 'react';
import { useParams, Navigate, Link } from 'react-router-dom';
import { ClipboardList, Users, Clock, ShieldCheck, LogOut, Check, Copy } from 'lucide-react';
import { useHouseholdStore } from '@/stores/householdStore';
import { useHouseholdData } from '@/hooks/useHouseholdData';
import { useHouseholdActions } from '@/hooks/useHouseholdActions';
import { useHouseholdRealtime } from '@/hooks/useHouseholdRealtime';
import { ConnectionStatus } from '@/components/ConnectionStatus';
import { MemberAvatar } from '@/components/MemberAvatar';
import { MonkeyMark } from '@/components/MonkeyMark';
import { Button } from '@/components/ui/button';
import { CompleteChoreDialog } from '@/components/CompleteChoreDialog';
import { ProfileDialog } from '@/components/ProfileDialog';
import { AllowanceDialog } from '@/components/AllowanceDialog';
import { WhatsNewDialog } from '@/components/WhatsNewDialog';
import { DisconnectionNoticeDialog } from '@/components/DisconnectionNoticeDialog';
import { SettingsDialog } from '@/components/SettingsDialog';
import { ChoresTab } from '@/components/tabs/ChoresTab';
import { TeamTab } from '@/components/tabs/TeamTab';
import { ActivityTab } from '@/components/tabs/ActivityTab';
import { cn } from '@/lib/utils';
import type { Chore } from '@/types/household';

type Tab = 'chores' | 'team' | 'activity';

const navItem = (active: boolean) =>
  cn(
    'flex min-h-14 flex-1 flex-col items-center justify-center gap-0.5 text-[13px] transition-colors',
    active ? 'font-extrabold text-foreground' : 'font-semibold text-muted-foreground hover:text-foreground',
  );

const navPill = (active: boolean) =>
  cn('grid h-[30px] w-14 place-items-center rounded-full', active && 'bg-highlight text-highlight-foreground');

export default function HouseholdDashboard() {
  const { id } = useParams<{ id: string }>();
  const { isAuthenticated, currentHouseholdId, currentMemberId, isAdmin, logout, removeMember, fetchHouseholdMembers } = useHouseholdStore();

  const { household, chores, isDataLoading, isRefreshing, refreshKey, refreshData, setHousehold, setChores, bumpRefreshKey } = useHouseholdData(id);
  const actions = useHouseholdActions({ household, chores, setChores, bumpRefreshKey });

  const { connectionState, reconnect } = useHouseholdRealtime({
    householdId: id ?? null,
    onRefreshNeeded: refreshData,
    enabled: isAuthenticated && currentHouseholdId === id,
  });

  const [activeTab, setActiveTab] = useState<Tab>('chores');
  const [completingChore, setCompletingChore] = useState<Chore | null>(null);
  const [profileOpen, setProfileOpen] = useState(false);
  const [allowanceOpen, setAllowanceOpen] = useState(false);
  const [whatsNewOpen, setWhatsNewOpen] = useState(false);
  const [hoveredMemberStatus, setHoveredMemberStatus] = useState<string | null>(null);
  const [slugCopied, setSlugCopied] = useState(false);

  const getHouseholdMembers = useHouseholdStore((s) => s.getHouseholdMembers);
  const members = getHouseholdMembers(id || '') || [];
  const currentMember = currentMemberId ? members.find((m) => m.id === currentMemberId) : undefined;

  if (!isAuthenticated || currentHouseholdId !== id) {
    return <Navigate to={`/access/${id}`} replace />;
  }

  if (isDataLoading) {
    return (
      <div className="min-h-screen flex items-center justify-center">
        <div className="text-center">
          <MonkeyMark className="mx-auto mb-4 h-20 w-20 animate-pulse" />
          <p className="text-muted-foreground">Loading household...</p>
        </div>
      </div>
    );
  }

  // Back to the start page, which must not send us straight back here (it opens a joined household).
  if (!household) return <Navigate to="/" replace state={{ stay: true }} />;

  const openCompleteDialog = (choreOrId: Chore | string) => {
    if (typeof choreOrId === 'string') {
      const chore = chores.find((c) => c.id === choreOrId);
      if (chore) setCompletingChore(chore);
    } else {
      setCompletingChore(choreOrId);
    }
  };

  const handleRemoveMember = async (memberId: string, pinCode: string) => {
    if (!currentMemberId) return false;
    const success = await removeMember(household.id, memberId, currentMemberId, pinCode);
    if (success) await fetchHouseholdMembers(household.id);
    return success;
  };

  return (
    <div className="min-h-screen pb-20" style={{ paddingBottom: 'calc(5rem + env(safe-area-inset-bottom))' }}>
      {/* Header */}
      <header className="sticky top-0 z-10 bg-background">
        <div className="max-w-3xl mx-auto px-3 py-3">
          <div className="flex items-center justify-between gap-1">
            <div className="flex min-w-0 items-center gap-2.5">
              <button
                onClick={() => setWhatsNewOpen(true)}
                className="grid h-12 w-12 shrink-0 place-items-center rounded-2xl bg-card shadow-card dark:bg-highlight hover:scale-105 transition-transform"
                title="What's New"
                aria-label="What's New"
              >
                <MonkeyMark className="h-11 w-11" />
              </button>
              <div className="min-w-0">
                <h1 className="truncate font-extrabold text-xl leading-tight">{household.name}</h1>
                <p className="flex items-center text-xs font-semibold text-muted-foreground whitespace-nowrap">
                  {members.length} member{members.length !== 1 ? 's' : ''}
                  {household.slug && (
                    <button
                      className="relative ml-2 inline-flex min-w-0 items-center gap-1 hover:underline after:absolute after:-inset-x-1 after:-inset-y-3.5 after:content-['']"
                      title="Copy household link"
                      onClick={() => {
                        navigator.clipboard.writeText(`${window.location.origin}/h/${household.slug}`);
                        setSlugCopied(true);
                        setTimeout(() => setSlugCopied(false), 2000);
                      }}
                    >
                      <span className="max-w-[14ch] truncate sm:max-w-none">/h/{household.slug}</span>
                      {slugCopied ? <Check className="w-3 h-3" /> : <Copy className="w-3 h-3" />}
                    </button>
                  )}
                </p>
              </div>
            </div>

            <div className="flex shrink-0 items-center">
              <ConnectionStatus
                connectionState={connectionState}
                onRefresh={refreshData}
                onReconnect={reconnect}
                isRefreshing={isRefreshing}
              />
              {currentMember && (
                <button
                  onClick={() => setProfileOpen(true)}
                  className="grid h-11 w-11 place-items-center rounded-full hover:ring-2 hover:ring-primary transition-all"
                  title="Edit profile"
                  aria-label="Edit profile"
                >
                  <MemberAvatar nickname={currentMember.nickname} color={currentMember.avatarColor} size="sm" />
                </button>
              )}
              <SettingsDialog
                householdId={household.id}
                currentSlug={household.slug}
                onSlugChanged={(slug) => setHousehold((prev) => prev ? { ...prev, slug } : prev)}
              />
              <Button
                variant="ghost"
                size="icon"
                onClick={logout}
                aria-label="Log out"
              >
                <LogOut className="w-5 h-5" />
              </Button>
            </div>
          </div>
        </div>
      </header>

      {/* Main Content */}
      <main className="max-w-3xl mx-auto px-4 pt-3">
        {activeTab === 'chores' && (
          <ChoresTab
            householdId={household.id}
            currentMemberId={currentMemberId}
            members={members}
            chores={chores}
            refreshKey={refreshKey}
            isAdmin={isAdmin}
            onCompleteChore={openCompleteDialog}
            onAssignChore={actions.handleAssignChore}
            onDeleteChore={actions.handleDeleteChore}
            onAddChore={actions.handleAddChore}
            onSetChoreRates={actions.handleSetChoreRates}
          />
        )}
        {activeTab === 'team' && (
          <TeamTab
            householdId={household.id}
            members={members}
            currentMemberId={currentMemberId}
            isAdmin={isAdmin}
            refreshKey={refreshKey}
            hoveredMemberStatus={hoveredMemberStatus}
            onHoverStatus={setHoveredMemberStatus}
            onGenerateInvite={actions.handleGenerateInvite}
            onRemoveMember={handleRemoveMember}
            onAssignmentChange={bumpRefreshKey}
          />
        )}
        {activeTab === 'activity' && (
          <ActivityTab householdId={household.id} refreshKey={refreshKey} />
        )}
      </main>

      {/* Bottom Tab Bar */}
      <nav className="fixed bottom-0 left-0 right-0 z-20 bg-card border-t border-border" style={{ paddingBottom: 'env(safe-area-inset-bottom)' }}>
        <div className="max-w-3xl mx-auto flex px-1.5 py-1">
          <button
            className={navItem(activeTab === 'chores')}
            onClick={() => setActiveTab('chores')}
          >
            <span className={navPill(activeTab === 'chores')}>
              <ClipboardList className="w-5 h-5" />
            </span>
            Chores
          </button>
          <button
            className={navItem(activeTab === 'team')}
            onClick={() => setActiveTab('team')}
          >
            <span className={navPill(activeTab === 'team')}>
              <Users className="w-5 h-5" />
            </span>
            Team
          </button>
          <button
            className={navItem(activeTab === 'activity')}
            onClick={() => setActiveTab('activity')}
          >
            <span className={navPill(activeTab === 'activity')}>
              <Clock className="w-5 h-5" />
            </span>
            Activity
          </button>
          <Link
            to={`/household/${id}/admin`}
            className={cn(navItem(false), !isAdmin && 'opacity-40 pointer-events-none')}
            aria-disabled={!isAdmin}
            tabIndex={isAdmin ? undefined : -1}
          >
            <span className={navPill(false)}>
              <ShieldCheck className="w-5 h-5" />
            </span>
            Admin
          </Link>
        </div>
      </nav>

      {/* Dialogs */}
      <CompleteChoreDialog
        chore={completingChore}
        open={completingChore !== null}
        onOpenChange={(open) => !open && setCompletingChore(null)}
        onComplete={actions.handleCompleteChore}
      />

      {currentMember && (
        <ProfileDialog
          open={profileOpen}
          onOpenChange={setProfileOpen}
          householdId={household.id}
          memberId={currentMember.id}
          currentNickname={currentMember.nickname}
          currentStatus={currentMember.status ?? ''}
          avatarColor={currentMember.avatarColor}
          onViewAllowance={() => setAllowanceOpen(true)}
        />
      )}

      <AllowanceDialog open={allowanceOpen} onOpenChange={setAllowanceOpen} />

      <WhatsNewDialog variant="controlled" open={whatsNewOpen} onOpenChange={setWhatsNewOpen} />

      <DisconnectionNoticeDialog
        householdId={household.id}
        memberId={currentMemberId}
        refreshKey={refreshKey}
        onCompleteChore={openCompleteDialog}
      />
    </div>
  );
}
