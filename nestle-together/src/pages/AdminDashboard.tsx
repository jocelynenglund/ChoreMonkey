import { useState } from 'react';
import { useParams, Navigate, Link } from 'react-router-dom';
import { ArrowLeft, ShieldCheck, ClipboardList, Wallet, Lock } from 'lucide-react';
import { useHouseholdStore } from '@/stores/householdStore';
import { ChoreManagement } from '@/features/admin';
import { SalaryAdmin } from '@/features/salary/components/SalaryAdmin';
import { PinSettingsTab } from '@/components/tabs/PinSettingsTab';
import { PinInput } from '@/components/PinInput';

type AdminTab = 'chores' | 'salaries' | 'settings';

export default function AdminDashboard() {
  const { id } = useParams<{ id: string }>();
  const { isAuthenticated, currentHouseholdId, isAdmin, accessHousehold } = useHouseholdStore();

  const [pinVerified, setPinVerified] = useState(isAdmin);
  const [activeTab, setActiveTab] = useState<AdminTab>('chores');
  const [pinError, setPinError] = useState(false);
  const [verifying, setVerifying] = useState(false);

  // Must be logged into this household
  if (!isAuthenticated || currentHouseholdId !== id) {
    return <Navigate to={`/access/${id}`} replace />;
  }

  const handlePinComplete = async (pin: string) => {
    if (!id) return;
    setVerifying(true);
    setPinError(false);
    const success = await accessHousehold(id, pin);
    if (success) {
      setPinVerified(true);
    } else {
      setPinError(true);
    }
    setVerifying(false);
  };

  if (!pinVerified) {
    return (
      <div className="min-h-screen flex flex-col items-center justify-center px-4 py-12">
        <div className="w-full max-w-sm">
          <Link
            to={`/household/${id}`}
            className="inline-flex min-h-11 items-center gap-2 font-bold hover:underline mb-6"
          >
            <ArrowLeft className="w-4 h-4" />
            Back to household
          </Link>

          <div className="card-elevated p-8 text-center">
            <div className="w-14 h-14 rounded-2xl bg-highlight flex items-center justify-center mx-auto mb-6">
              <ShieldCheck className="w-7 h-7 text-highlight-foreground" />
            </div>
            <h1 className="text-xl font-bold mb-1">Admin Access</h1>
            <p className="text-muted-foreground mb-8 text-sm">
              Enter the admin PIN to continue
            </p>
            <PinInput onComplete={handlePinComplete} error={pinError} disabled={verifying} />
            {pinError && (
              <p className="text-sm text-destructive mt-3">Incorrect PIN. Try again.</p>
            )}
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="min-h-screen pb-8">
      <header className="sticky top-0 z-10 bg-background">
        <div className="max-w-3xl mx-auto px-3 py-2 flex items-center gap-2">
          <Link
            to={`/household/${id}`}
            className="inline-flex h-11 w-11 items-center justify-center rounded-full hover:bg-card transition-colors"
            aria-label="Back to household"
          >
            <ArrowLeft className="w-5 h-5" />
          </Link>
          <ShieldCheck className="w-6 h-6" />
          <h1 className="font-extrabold text-2xl">Admin Panel</h1>
        </div>

        {/* Admin sub-tabs */}
        <div className="max-w-3xl mx-auto px-4 flex gap-1 pb-2">
          {([
            { key: 'chores', label: 'Chores', icon: ClipboardList },
            { key: 'salaries', label: 'Salaries', icon: Wallet },
            { key: 'settings', label: 'Settings', icon: Lock },
          ] as { key: AdminTab; label: string; icon: React.ElementType }[]).map(({ key, label, icon: Icon }) => (
            <button
              key={key}
              onClick={() => setActiveTab(key)}
              className={`flex min-h-11 items-center gap-1.5 px-4 rounded-full text-sm font-extrabold transition-colors ${
                activeTab === key
                  ? 'bg-primary text-primary-foreground'
                  : 'bg-card text-card-foreground hover:bg-muted'
              }`}
            >
              <Icon className="w-3.5 h-3.5" />
              {label}
            </button>
          ))}
        </div>
      </header>

      <main className="max-w-3xl mx-auto px-4 pt-6">
        {activeTab === 'chores' && <ChoreManagement />}
        {activeTab === 'salaries' && <SalaryAdmin />}
        {activeTab === 'settings' && (
          <div className="card-elevated p-4">
            <PinSettingsTab householdId={id!} />
          </div>
        )}
      </main>
    </div>
  );
}
