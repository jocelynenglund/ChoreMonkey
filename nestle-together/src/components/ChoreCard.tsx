import { Check, Trash2, User, Users, Repeat, Clock, ChevronDown, History } from 'lucide-react';
import { cn } from '@/lib/utils';
import type { Chore, Member, ChoreFrequency, ChoreCompletion } from '@/types/household';
import { MemberAvatar } from './MemberAvatar';
import { Button } from '@/components/ui/button';
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
  DropdownMenuCheckboxItem,
} from '@/components/ui/dropdown-menu';
import {
  Collapsible,
  CollapsibleContent,
  CollapsibleTrigger,
} from '@/components/ui/collapsible';
import { useState, useEffect } from 'react';
import { useHouseholdStore } from '@/stores/householdStore';

interface ChoreCardProps {
  chore: Chore;
  members: Member[];
  currentMemberId?: string;
  isAdmin?: boolean;
  onComplete: () => void;
  onAssign: (memberIds?: string[], assignToAll?: boolean) => void;
  onDelete: () => void;
}

function formatFrequency(frequency?: ChoreFrequency): string {
  if (!frequency) return '';
  switch (frequency.type) {
    case 'daily':
      return 'Daily';
    case 'weekly':
      if (frequency.days && frequency.days.length > 0) {
        const dayNames = frequency.days.map(d => d.charAt(0).toUpperCase() + d.slice(1, 3));
        return dayNames.join(', ');
      }
      return 'Weekly';
    case 'interval':
      return `Every ${frequency.intervalDays} days`;
    case 'once':
    default:
      return 'One-time';
  }
}

function formatCompletionDate(date: Date): string {
  const now = new Date();
  const d = new Date(date);
  const diff = now.getTime() - d.getTime();
  const days = Math.floor(diff / (1000 * 60 * 60 * 24));
  
  const time = d.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
  
  if (days === 0) return `Today at ${time}`;
  if (days === 1) return `Yesterday at ${time}`;
  if (days < 7) return `${days} days ago`;
  return d.toLocaleDateString([], { month: 'short', day: 'numeric' });
}

export function ChoreCard({
  chore,
  members,
  currentMemberId,
  isAdmin = false,
  onComplete,
  onAssign,
  onDelete,
}: ChoreCardProps) {
  const [selectedMembers, setSelectedMembers] = useState<string[]>(chore.assignedTo || []);
  const [assignToAll, setAssignToAll] = useState(chore.assignedToAll || false);
  const [isExpanded, setIsExpanded] = useState(false);
  const [history, setHistory] = useState<ChoreCompletion[]>([]);
  const [historyLoaded, setHistoryLoaded] = useState(false);
  
  const fetchChoreHistory = useHouseholdStore((s) => s.fetchChoreHistory);
  
  const assignedMembers = (members || []).filter((m) => chore.assignedTo?.includes(m.id));
  const isRecurring = chore.frequency && chore.frequency.type !== 'once';
  
  const currentUserCompletion = chore.memberCompletions?.find(mc => mc.memberId === currentMemberId);
  const currentUserCompletedToday = currentUserCompletion?.completedToday ?? false;

  // Load history when expanded
  useEffect(() => {
    if (isExpanded && !historyLoaded) {
      fetchChoreHistory(chore.householdId, chore.id).then((completions) => {
        setHistory(completions);
        setHistoryLoaded(true);
      });
    }
  }, [isExpanded, historyLoaded, chore.householdId, chore.id, fetchChoreHistory]);

  const handleAssignmentChange = (memberId: string, checked: boolean) => {
    let newSelection: string[];
    if (checked) {
      newSelection = [...selectedMembers, memberId];
    } else {
      newSelection = selectedMembers.filter(id => id !== memberId);
    }
    setSelectedMembers(newSelection);
    setAssignToAll(false);
    onAssign(newSelection.length > 0 ? newSelection : undefined, false);
  };

  const handleAssignToAll = () => {
    const allMemberIds = (members ?? []).map(m => m.id);
    setSelectedMembers(allMemberIds);
    setAssignToAll(true);
    onAssign(allMemberIds, true);
  };

  const handleUnassign = () => {
    setSelectedMembers([]);
    setAssignToAll(false);
    onAssign(undefined, false);
  };

  return (
    <Collapsible open={isExpanded} onOpenChange={setIsExpanded}>
      <div
        className={cn(
          'card-elevated transition-all duration-200 animate-scale-in',
          chore.completed && !isRecurring && 'opacity-60'
        )}
      >
        <div className="p-3 sm:p-4 flex flex-wrap items-center gap-2 sm:flex-nowrap sm:gap-4">
          {/* Complete button */}
          {isRecurring ? (
            <Button
              size="sm"
              variant={currentUserCompletedToday ? "secondary" : "outline"}
              onClick={onComplete}
              className="flex-shrink-0 gap-1"
              disabled={currentUserCompletedToday}
            >
              <Check className="w-4 h-4" />
              {currentUserCompletedToday ? 'Done' : 'Done'}
            </Button>
          ) : (
            <button
              onClick={chore.completed ? undefined : onComplete}
              disabled={chore.completed}
              className={cn(
                'relative after:absolute after:-inset-2 after:content-[\'\'] w-7 h-7 rounded-full border-2 flex items-center justify-center transition-all duration-200 flex-shrink-0',
                chore.completed
                  ? 'bg-success border-success text-success-foreground cursor-default'
                  : 'border-input hover:border-primary hover:bg-muted cursor-pointer'
              )}
            >
              {chore.completed && <Check className="w-4 h-4" />}
            </button>
          )}

          <div className="flex-1 min-w-0">
            <h3
              className={cn(
                'font-sans text-base font-extrabold text-foreground break-words transition-all',
                chore.completed && !isRecurring && 'line-through text-muted-foreground'
              )}
            >
              {chore.displayName}
            </h3>
            <div className="flex items-center gap-3 text-sm text-muted-foreground">
              {chore.description && (
                <span className="truncate">{chore.description}</span>
              )}
            </div>
            <div className="flex items-center gap-3 mt-1 text-xs text-muted-foreground flex-wrap">
              {chore.frequency && (
                <span className="flex items-center gap-1">
                  <Repeat className="w-3 h-3" />
                  {formatFrequency(chore.frequency)}
                </span>
              )}
              {/* Assignee label */}
              {chore.assignedToAll ? (
                <span className="flex items-center gap-1 font-bold text-foreground">
                  <Users className="w-3 h-3" />
                  Everyone
                </span>
              ) : assignedMembers.length > 0 ? (
                <span className="flex items-center gap-1">
                  <User className="w-3 h-3" />
                  {assignedMembers.map(m => m.nickname).join(', ')}
                </span>
              ) : (
                <span className="flex items-center gap-1 italic">
                  <User className="w-3 h-3" />
                  Unassigned
                </span>
              )}
            </div>
            
            {/* Multi-user completion status - compact on mobile */}
            {isRecurring && (chore.assignedToAll || assignedMembers.length > 1) && chore.memberCompletions && (
              <div className="flex items-center gap-1 sm:gap-2 mt-2 flex-wrap">
                {(chore.memberCompletions ?? []).map(mc => {
                  const member = (members ?? []).find(m => m.id === mc.memberId);
                  if (!member) return null;
                  return (
                    <div 
                      key={mc.memberId}
                      className={cn(
                        "flex items-center gap-1 rounded-full text-xs",
                        "p-0.5 sm:px-2 sm:py-1", // Compact on mobile
                        mc.completedToday 
                          ? "bg-success-soft text-success-soft-foreground" 
                          : "bg-muted text-muted-foreground"
                      )}
                      title={`${member.nickname}${mc.completedToday ? ' ✓' : ''}`}
                    >
                      <div className="relative">
                        <MemberAvatar nickname={member.nickname} color={member.avatarColor} size="xs" />
                        {mc.completedToday && (
                          <div className="absolute -bottom-0.5 -right-0.5 w-3 h-3 bg-success rounded-full flex items-center justify-center sm:hidden">
                            <Check className="w-2 h-2 text-success-foreground" />
                          </div>
                        )}
                      </div>
                      <span className="hidden sm:inline">{member.nickname}</span>
                      {mc.completedToday && <Check className="w-3 h-3 hidden sm:block" />}
                    </div>
                  );
                })}
              </div>
            )}
          </div>

          <div className="flex shrink-0 basis-full items-center justify-end gap-1 sm:basis-auto">
            {/* Expand button for history */}
            <CollapsibleTrigger asChild>
              <button 
                className="grid h-11 w-11 place-items-center rounded-full hover:bg-muted transition-colors text-muted-foreground"
                title="View history"
              >
                <ChevronDown className={cn(
                  "w-4 h-4 transition-transform",
                  isExpanded && "rotate-180"
                )} />
              </button>
            </CollapsibleTrigger>

            {/* Assignment dropdown */}
            <DropdownMenu>
              <DropdownMenuTrigger asChild>
                <button className="grid h-11 w-11 place-items-center rounded-full hover:bg-muted transition-colors">
                  {assignedMembers.length > 1 || chore.assignedToAll ? (
                    <div className="w-8 h-8 rounded-full bg-muted flex items-center justify-center">
                      <Users className="w-4 h-4" />
                    </div>
                  ) : assignedMembers.length === 1 ? (
                    <MemberAvatar
                      nickname={assignedMembers[0].nickname}
                      color={assignedMembers[0].avatarColor}
                      size="sm"
                    />
                  ) : (
                    <div className="w-8 h-8 rounded-full border-2 border-dashed border-input flex items-center justify-center">
                      <User className="w-4 h-4 text-muted-foreground" />
                    </div>
                  )}
                </button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end" className="w-48">
                <DropdownMenuItem onClick={handleUnassign}>
                  <User className="w-4 h-4 mr-2" />
                  Unassigned
                </DropdownMenuItem>
                <DropdownMenuItem onClick={handleAssignToAll}>
                  <Users className="w-4 h-4 mr-2" />
                  Everyone
                </DropdownMenuItem>
                <DropdownMenuSeparator />
                {(members ?? []).map((member) => (
                  <DropdownMenuCheckboxItem
                    key={member.id}
                    checked={selectedMembers.includes(member.id)}
                    onCheckedChange={(checked) => handleAssignmentChange(member.id, checked)}
                  >
                    <MemberAvatar
                      nickname={member.nickname}
                      color={member.avatarColor}
                      size="sm"
                      className="mr-2"
                    />
                    {member.nickname}
                  </DropdownMenuCheckboxItem>
                ))}
              </DropdownMenuContent>
            </DropdownMenu>

            {isAdmin && (
              <button
                onClick={onDelete}
                className="grid h-11 w-11 place-items-center rounded-full hover:bg-destructive-soft text-muted-foreground hover:text-destructive transition-colors"
                title="Delete chore (admin only)"
              >
                <Trash2 className="w-4 h-4" />
              </button>
            )}
          </div>
        </div>

        {/* Collapsible history section */}
        <CollapsibleContent>
          <div className="px-4 pb-4 pt-2 border-t border-border">
            <div className="flex items-center gap-2 mb-3 text-sm font-medium text-muted-foreground">
              <History className="w-4 h-4" />
              Completion History
            </div>
            {history.length === 0 ? (
              <p className="text-sm text-muted-foreground italic">No completions yet</p>
            ) : (
              <div className="space-y-2 max-h-48 overflow-y-auto">
                {(history ?? []).slice(0, 10).map((completion, idx) => {
                  const member = (members ?? []).find(m => m.id === completion.completedBy);
                  return (
                    <div 
                      key={idx} 
                      className="flex items-center gap-3 text-sm"
                    >
                      {member ? (
                        <MemberAvatar 
                          nickname={member.nickname} 
                          color={member.avatarColor} 
                          size="xs" 
                        />
                      ) : (
                        <div className="w-5 h-5 rounded-full bg-muted" />
                      )}
                      <span className="font-medium">
                        {member?.nickname ?? 'Unknown'}
                      </span>
                      <span className="text-muted-foreground">
                        {formatCompletionDate(completion.completedAt)}
                      </span>
                    </div>
                  );
                })}
                {history.length > 10 && (
                  <p className="text-xs text-muted-foreground">
                    +{history.length - 10} more...
                  </p>
                )}
              </div>
            )}
          </div>
        </CollapsibleContent>
      </div>
    </Collapsible>
  );
}
