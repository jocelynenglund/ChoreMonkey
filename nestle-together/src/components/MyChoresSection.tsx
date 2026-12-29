import { useEffect, useState } from 'react';
import { useHouseholdStore } from '@/stores/householdStore';
import type { MyChoresResponse } from '@/types/household';
import { MonkeyMark } from '@/components/MonkeyMark';
import { cn } from '@/lib/utils';
import { Button } from '@/components/ui/button';
import { Check, CheckCircle2, AlertTriangle, Clock, Sparkles, X } from 'lucide-react';
import {
  Accordion,
  AccordionContent,
  AccordionItem,
  AccordionTrigger,
} from '@/components/ui/accordion';

interface MyChoreSectionProps {
  householdId: string;
  memberId: string;
  onCompleteChore?: (choreId: string) => void;
}

const countBubble = 'grid h-[26px] min-w-[26px] place-items-center rounded-full px-2 text-[15px] font-extrabold';

function formatCompletedTime(date: Date): string {
  const now = new Date();
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  const completedDate = new Date(date.getFullYear(), date.getMonth(), date.getDate());
  
  if (completedDate.getTime() === today.getTime()) {
    // Today - show time
    return date.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
  } else {
    // Past days - show short date
    return date.toLocaleDateString([], { month: 'short', day: 'numeric' });
  }
}

export function MyChoresSection({ householdId, memberId, onCompleteChore }: MyChoreSectionProps) {
  const [myChores, setMyChores] = useState<MyChoresResponse | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const { fetchMyChores, acknowledgeMissed } = useHouseholdStore();

  const loadMyChores = async () => {
    setIsLoading(true);
    const data = await fetchMyChores(householdId, memberId);
    setMyChores(data);
    setIsLoading(false);
  };

  useEffect(() => {
    loadMyChores();
  }, [householdId, memberId]);

  const handleDidntDo = async (choreId: string, periodKey: string, e: React.MouseEvent) => {
    e.stopPropagation(); // Don't trigger the complete action
    const success = await acknowledgeMissed(householdId, choreId, memberId, periodKey);
    if (success) {
      await loadMyChores(); // Refresh to remove the acknowledged item
    }
  };

  if (isLoading) {
    return (
      <div className="space-y-4">
        <div className="h-24 bg-muted animate-pulse rounded-lg" />
        <div className="h-24 bg-muted animate-pulse rounded-lg" />
      </div>
    );
  }

  if (!myChores) {
    return (
      <div className="text-center text-muted-foreground py-8">
        Unable to load your chores
      </div>
    );
  }

  const hasOverdue = (myChores.overdue?.length ?? 0) > 0;
  const hasPending = (myChores.pending?.length ?? 0) > 0;
  const hasCompleted = (myChores.completed?.length ?? 0) > 0;
  const allDone = !hasOverdue && !hasPending;

  return (
    <div className="space-y-4">
      {/* All Done Message */}
      {allDone && (
        <section className="flex items-center gap-3 rounded-3xl bg-success px-4 py-4 text-success-foreground">
          <Sparkles className="h-6 w-6 shrink-0" />
          <div>
            <p className="font-display text-xl font-extrabold leading-tight">All caught up! 🎉</p>
            <p className="text-sm font-semibold">No pending or overdue chores</p>
          </div>
        </section>
      )}

      {/* Overdue Section */}
      {hasOverdue && (
        <section className="rounded-3xl bg-destructive px-4 py-3 text-destructive-foreground">
          <div className="flex items-center gap-2 mb-2">
            <AlertTriangle className="h-5 w-5" />
            <h3 className="text-xl font-extrabold">Overdue</h3>
            <span className={cn(countBubble, 'ml-auto bg-destructive-foreground text-destructive')}>
              {myChores.overdue?.length ?? 0}
            </span>
          </div>
          <ul className="space-y-2">
            {(myChores.overdue ?? []).map((chore) => (
              <li
                key={`${chore.choreId}-${chore.periodKey}`}
                className="flex items-center justify-between gap-2 rounded-2xl bg-card py-1 pl-3.5 pr-1 text-card-foreground"
              >
                <div
                  className="flex min-h-12 min-w-0 flex-1 cursor-pointer flex-col justify-center leading-tight"
                  onClick={() => onCompleteChore?.(chore.choreId)}
                  title="Complete retroactively"
                >
                  <span className="text-base font-extrabold break-words">{chore.displayName}</span>
                  <span className="text-sm font-bold text-destructive">
                    {chore.frequencyType && `${chore.frequencyType}, `}
                    {chore.overduePeriod}
                  </span>
                </div>
                <Button
                  variant="ghost"
                  className="shrink-0 gap-1 rounded-xl bg-destructive-soft px-3 font-extrabold text-destructive-soft-foreground hover:bg-destructive-soft hover:text-destructive-soft-foreground"
                  onClick={(e) => handleDidntDo(chore.choreId, chore.periodKey, e)}
                  title="Didn't do - acknowledge and dismiss"
                >
                  <X />
                  Didn't do
                </Button>
              </li>
            ))}
          </ul>
          <p className="mt-2 text-sm font-semibold leading-snug">
            Tap chore to complete retroactively, or "Didn't do" to dismiss
          </p>
        </section>
      )}

      {/* Pending Section */}
      {hasPending && (
        <section className="rounded-3xl bg-card px-4 pb-1 pt-3 text-card-foreground shadow-card">
          <div className="flex items-center gap-2 mb-1.5">
            <Clock className="h-5 w-5" />
            <h3 className="text-xl font-extrabold">To Do</h3>
            <span className={cn(countBubble, 'ml-auto bg-highlight text-highlight-foreground')}>
              {myChores.pending?.length ?? 0}
            </span>
          </div>
          <ul>
            {(myChores.pending ?? []).map((chore) => (
              <li
                key={chore.choreId}
                className="flex min-h-14 cursor-pointer items-center gap-3 border-t-2 border-muted py-2"
                onClick={() => onCompleteChore?.(chore.choreId)}
              >
                <span className="h-7 w-7 shrink-0 rounded-full border-[2.5px] border-input" aria-hidden="true" />
                <div className="min-w-0 flex-1 leading-tight">
                  <span className="text-base font-extrabold break-words">{chore.displayName}</span>
                  {chore.frequencyType && (
                    <span className="text-sm font-semibold text-muted-foreground ml-2">
                      ({chore.frequencyType})
                    </span>
                  )}
                </div>
                {chore.dueDescription && (
                  <span className="shrink-0 text-sm font-bold text-muted-foreground">
                    {chore.dueDescription}
                  </span>
                )}
              </li>
            ))}
          </ul>
        </section>
      )}

      {/* Completed Section */}
      {hasCompleted && (
        <Accordion type="single" collapsible className="w-full">
          <AccordionItem value="completed" className="rounded-3xl border-0 bg-success text-success-foreground">
            <AccordionTrigger className="min-h-14 px-4 py-3 hover:no-underline">
              <div className="flex items-center gap-2">
                <CheckCircle2 className="h-5 w-5" />
                <span className="font-display text-xl font-extrabold">Completed</span>
                <span className={cn(countBubble, 'bg-success-foreground text-success')}>
                  {myChores.completed?.length ?? 0}
                </span>
              </div>
            </AccordionTrigger>
            <AccordionContent className="px-4 pb-3">
              <ul className="space-y-2">
                {(myChores.completed ?? []).map((chore) => (
                  <li key={chore.choreId} className="flex min-h-11 items-center gap-3">
                    <span className="grid h-8 w-8 shrink-0 place-items-center rounded-full bg-highlight text-highlight-foreground">
                      <Check className="h-5 w-5" strokeWidth={3.5} />
                    </span>
                    <span className="min-w-0 flex-1 text-base font-extrabold leading-tight break-words">
                      {chore.displayName}
                      {chore.completedByName && (
                        <span className="ml-2 text-sm font-semibold">✓ {chore.completedByName}</span>
                      )}
                    </span>
                    <span className="shrink-0 text-sm font-bold">
                      {chore.completedAt instanceof Date
                        ? formatCompletedTime(chore.completedAt)
                        : ''}
                    </span>
                  </li>
                ))}
              </ul>
              <MonkeyMark className="ml-auto -mb-3 mt-1 block h-24 w-24" />
            </AccordionContent>
          </AccordionItem>
        </Accordion>
      )}
    </div>
  );
}
