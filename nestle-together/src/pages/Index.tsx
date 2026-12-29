import { Link, Navigate, useLocation } from 'react-router-dom';
import { Users, Home, Lock, Coins, Check } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { MonkeyMark } from '@/components/MonkeyMark';
import { Leaves } from '@/components/Leaves';
import { useHouseholdStore } from '@/stores/householdStore';

const FACTS = [
  { icon: Users, title: 'Share it out', text: 'Give a chore to one person or to everyone.' },
  { icon: Coins, title: 'Allowance, worked out', text: 'You set what a missed chore costs and what a bonus chore adds.' },
  { icon: Lock, title: 'Your household', text: 'Join with an invite link, get in with the household PIN.' },
];

// The monkey peeking over an example of what the app keeps track of. A picture, not data.
function PaydayCard() {
  return (
    <div className="mx-auto w-full max-w-sm" aria-hidden="true">
      <MonkeyMark className="mx-auto -mb-[1.6rem] block h-44 w-44 lg:-mb-8 lg:h-56 lg:w-56" />
      <div className="relative rounded-3xl bg-card text-left text-card-foreground shadow-soft">
        <div className="absolute -top-3 left-1/2 flex w-52 -translate-x-1/2 justify-between lg:w-64">
          <span className="h-7 w-12 rounded-2xl bg-[#5A3212]" />
          <span className="h-7 w-12 rounded-2xl bg-[#5A3212]" />
        </div>
        <div className="flex items-center gap-3 px-5 pb-3 pt-7 font-extrabold">
          <span className="h-7 w-7 rounded-full border-[2.5px] border-input" />
          <span className="flex-1">Set the table</span>
          <span className="text-sm text-muted-foreground">Bo</span>
        </div>
        <div className="flex items-center gap-3 bg-success px-5 py-3 text-lg font-extrabold text-success-foreground">
          <span className="grid h-8 w-8 place-items-center rounded-full bg-highlight text-highlight-foreground">
            <Check className="h-5 w-5" strokeWidth={3.5} />
          </span>
          <span className="flex-1">
            Wash the car <span className="block text-sm font-bold">bonus chore</span>
          </span>
          <span className="text-base">+25 kr</span>
        </div>
        <div className="flex items-center justify-between px-5 pb-3 pt-2 font-display font-extrabold">
          <span className="text-xl">Net Pay</span>
          <span className="whitespace-nowrap text-4xl">210.00 kr</span>
        </div>
      </div>
    </div>
  );
}

const Index = () => {
  // The installed app always opens here: a device that already joined goes straight to its household.
  const { isAuthenticated, currentHouseholdId } = useHouseholdStore();
  const stay = (useLocation().state as { stay?: boolean } | null)?.stay;
  if (isAuthenticated && currentHouseholdId && !stay) return <Navigate to={`/household/${currentHouseholdId}`} replace />;

  return (
    <div className="relative flex min-h-screen flex-col overflow-hidden">
      <Leaves corner="left" />
      <Leaves corner="right" />

      <main className="relative mx-auto flex w-full max-w-5xl flex-1 flex-col justify-center gap-6 px-6 py-6 lg:gap-14">
        <div className="animate-slide-up flex flex-col items-center gap-5 text-center lg:flex-row lg:gap-16 lg:text-left">
          <p className="font-display text-4xl font-extrabold lg:hidden">ChoreMonkey</p>

          <div className="w-full lg:order-2 lg:max-w-md lg:flex-1">
            <PaydayCard />
          </div>

          <div className="flex w-full flex-col items-center gap-4 lg:flex-1 lg:items-start">
            <p className="hidden font-display text-4xl font-extrabold lg:block">ChoreMonkey</p>
            <h1 className="text-4xl font-extrabold leading-[1.02] sm:text-5xl lg:text-[4.25rem]">
              Chores aren’t <br className="hidden lg:inline" />
              fun. <br className="lg:hidden" />
              Payday is.
            </h1>
            <p className="max-w-md text-balance text-base font-semibold text-muted-foreground lg:text-xl">
              A missed required chore can take off what you decide. Bonus chores add to it. The monkey does the sums.
            </p>
            <div className="flex w-full flex-col gap-3 sm:w-auto sm:flex-row">
              <Button asChild size="lg" className="h-14 gap-2 text-base font-extrabold">
                <Link to="/create">
                  <Home />
                  Create Household
                </Link>
              </Button>
              <Button asChild size="lg" variant="outline" className="h-14 gap-2 border-0 text-base font-extrabold shadow-card">
                <Link to="/join">
                  <Users />
                  Join Household
                </Link>
              </Button>
            </div>
          </div>
        </div>

        <ul className="hidden gap-8 md:grid md:grid-cols-3">
          {FACTS.map(({ icon: Icon, title, text }) => (
            <li key={title} className="flex gap-3">
              <Icon className="mt-0.5 h-6 w-6 shrink-0" />
              <span className="text-muted-foreground">
                <strong className="block font-extrabold text-foreground">{title}</strong>
                {text}
              </span>
            </li>
          ))}
        </ul>
      </main>

      <footer className="relative mx-auto flex w-full max-w-5xl items-center justify-between gap-4 px-6 pb-3 text-sm font-semibold">
        <span className="flex items-center gap-1.5">
          Made with
          <svg viewBox="0 0 28 22" className="h-4 w-5" role="img" aria-label="bananas">
            <path d="M4 7C6 17 18 20 24 12L22 8C17 13 10 11 8 5Z" fill="#FFF0A8" stroke="currentColor" strokeWidth="1.8" strokeLinejoin="round" />
          </svg>
          for families
        </span>
        <Link to="/changelog" className="inline-flex min-h-11 items-center font-extrabold underline underline-offset-4">
          What's New
        </Link>
      </footer>
    </div>
  );
};

export default Index;
