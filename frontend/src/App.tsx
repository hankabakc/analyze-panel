import { AuthProvider, useAuth } from './lib/auth-context';
import { AuthController } from './features/auth/components/AuthForms';
import { MustChangePasswordScreen } from './features/auth/components/MustChangePasswordScreen';
import { ChangePasswordScreen } from './features/auth/components/ChangePasswordScreen';
import ManagerDashboard from './pages/ManagerDashboard';
import TeacherDashboard from './pages/TeacherDashboard';
import StudentDashboard from './pages/StudentDashboard';
import AnalysisDetail from './pages/AnalysisDetail';
import CumulativeAnalysis from './pages/CumulativeAnalysis';
import LeaderboardPage from './pages/LeaderboardPage';
import ReportsPage from './pages/ReportsPage';
import { Toaster } from 'sonner';
import { LogOut, LayoutDashboard, Settings, User, Trophy, FileBarChart2 } from 'lucide-react';
import { BrowserRouter, Routes, Route, Navigate, useNavigate, useLocation } from 'react-router-dom';

/**
 * RoleBasedDashboard: Kullanıcının rolüne göre ana sayfasını belirler.
 */
function RoleBasedDashboard() {
  const { user } = useAuth();

  switch (user?.role) {
    case 'MANAGER': return <ManagerDashboard />;
    case 'TEACHER': return <TeacherDashboard />;
    case 'STUDENT': return <StudentDashboard />;
    default: return <Navigate to="/" />;
  }
}

/**
 * AppContent: Uygulamanın ana içerik ve navigasyon yönetim merkezidir.
 */
function AppContent() {
  const { user, isAuthenticated, isLoading, logout } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();

  if (isLoading) return (
    <div className="h-screen w-full flex flex-col items-center justify-center gap-6 bg-[#F8FAFC]">
      <div className="w-12 h-12 border-[6px] border-cyan-500 border-t-transparent rounded-full animate-spin"></div>
      <p className="text-[10px] font-black uppercase tracking-[0.4em] text-slate-400">Sistem Yükleniyor</p>
    </div>
  );

  if (!isAuthenticated) {
    return (
      <div className="auth-gradient min-h-screen w-full flex items-center justify-center p-4 relative overflow-hidden">
        <div className="absolute top-[-10%] left-[-10%] w-[40%] h-[40%] bg-cyan-500/5 rounded-full blur-[120px]"></div>
        <div className="absolute bottom-[-10%] right-[-10%] w-[40%] h-[40%] bg-blue-500/5 rounded-full blur-[120px]"></div>
        <div className="w-full flex flex-col items-center gap-12 z-10">
          <div className="text-center animate-in fade-in slide-in-from-top-10 duration-1000">
            <h1 className="text-3xl sm:text-5xl lg:text-6xl font-black tracking-tighter text-slate-900 flex items-center justify-center gap-2 sm:gap-3 flex-wrap">
              <span>ANALİZ</span>
              <span className="text-cyan-500 italic">SİSTEMİ</span>
            </h1>
          </div>
          <AuthController />
          <p className="text-slate-300 text-[10px] font-black tracking-[0.4em] uppercase">Analysis Platform &bull; Core System</p>
        </div>
      </div>
    );
  }

  // T-009 / T-011: Kullanıcının ilk girişinde şifre değiştirmesi zorunludur (IST-01 §3.2)
  if (user?.mustChangePassword) {
    return <MustChangePasswordScreen />;
  }

  return (
    <div className="min-h-screen bg-[#F8FAFC] flex flex-col">
      <nav className="h-16 sm:h-20 lg:h-24 bg-white/70 backdrop-blur-3xl border-b border-slate-100 flex items-center justify-between px-4 sm:px-8 lg:px-12 sticky top-0 z-50">
        <div className="flex items-center gap-3 sm:gap-6 lg:gap-16">
          <div className="flex items-center gap-2 sm:gap-3 cursor-pointer shrink-0" onClick={() => navigate('/')}>
             <div className="w-9 h-9 sm:w-10 sm:h-10 bg-slate-900 rounded-xl flex items-center justify-center text-white font-black text-lg sm:text-xl italic shrink-0">A</div>
             <h1 className="text-lg sm:text-xl lg:text-2xl font-black text-slate-900 tracking-tighter whitespace-nowrap">
                ANALİZ <span className="text-cyan-500 italic">SİSTEMİ</span>
             </h1>
          </div>
          <div className="hidden lg:flex items-center gap-10">
            {[
                { label: 'Dashboard', icon: LayoutDashboard, path: '/' },
                { label: 'Raporlar', icon: FileBarChart2, path: '/raporlar' },
                { label: 'Liderlik Tablosu', icon: Trophy, path: '/liderlik' },
                // T-018: Şifre değiştirme ekranı buradan açılır; nav paylaşıldığı için üç rolde de erişilebilir.
                { label: 'Ayarlar', icon: Settings, path: '/sifre-degistir' }
            ].map((item) => {
                const active = item.path !== undefined && location.pathname === item.path;
                return (
                  <button
                    key={item.label}
                    type="button"
                    onClick={() => { if (item.path) navigate(item.path); }}
                    aria-current={active ? 'page' : undefined}
                    className={`tap-44 flex items-center gap-2.5 font-black text-[10px] uppercase tracking-[0.2em] transition-all hover:text-cyan-600 rounded-lg focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-cyan-500 focus-visible:ring-offset-2 ${active ? 'text-cyan-600 border-b-2 border-cyan-500 pb-2' : 'text-slate-400 pb-2'}`}
                  >
                    <item.icon className="h-4 w-4" /> {item.label}
                  </button>
                );
            })}
          </div>
        </div>
        
        <div className="flex items-center gap-2 sm:gap-4 lg:gap-8 min-w-0">
          <div className="flex flex-col items-end min-w-0">
            <span className="text-xs sm:text-sm font-black text-slate-800 tracking-tight truncate max-w-[110px] sm:max-w-[160px] lg:max-w-none">{user?.fullName}</span>
            <span className="text-[8px] sm:text-[9px] font-black uppercase tracking-widest bg-slate-900 text-white px-2 py-0.5 rounded mt-0.5">{user?.role}</span>
          </div>
          <div className="hidden sm:flex h-10 w-10 sm:h-12 sm:w-12 rounded-2xl bg-slate-100 border-2 border-white shadow-xl items-center justify-center text-slate-500 group cursor-pointer hover:scale-110 transition-transform shrink-0">
             <User className="h-5 w-5 sm:h-6 sm:w-6 group-hover:text-cyan-600 transition-colors" />
          </div>
          <button onClick={logout} aria-label="Çıkış Yap" className="tap-44 min-w-[44px] min-h-[44px] flex items-center justify-center p-2.5 sm:p-3 text-red-400 hover:text-red-600 hover:bg-red-50 rounded-2xl transition-all active:scale-90 shrink-0">
            <LogOut className="h-5 w-5 sm:h-6 sm:w-6" />
          </button>
        </div>
      </nav>

      <main className="flex-1 container mx-auto py-6 sm:py-10 lg:py-16 px-4 sm:px-8 lg:px-12 pb-24 lg:pb-16 max-w-7xl">
        <Routes>
          <Route path="/" element={<RoleBasedDashboard />} />
          <Route path="/liderlik" element={<LeaderboardPage />} />
          <Route path="/raporlar" element={<ReportsPage />} />
          <Route path="/sifre-degistir" element={<ChangePasswordScreen />} />
          <Route path="/analysis/:reportId" element={<AnalysisDetail />} />
          <Route path="/analysis/cumulative/:studentId" element={<CumulativeAnalysis />} />
          <Route path="*" element={<Navigate to="/" />} />
        </Routes>
      </main>

      {/* Mobil Alt Gezinti Çubuğu (Bottom Navigation Bar - IST-02 §1.1 / T-048) */}
      <nav aria-label="Mobil Gezinme" className="lg:hidden fixed bottom-0 inset-x-0 bg-white/95 backdrop-blur-2xl border-t border-slate-200 z-50 px-2 py-1 flex items-center justify-around shadow-2xl safe-area-bottom">
        {[
            { label: 'Dashboard', icon: LayoutDashboard, path: '/' },
            { label: 'Raporlar', icon: FileBarChart2, path: '/raporlar' },
            { label: 'Liderlik Tablosu', icon: Trophy, path: '/liderlik' },
            { label: 'Ayarlar', icon: Settings, path: '/sifre-degistir' }
        ].map((item) => {
            const active = location.pathname === item.path;
            return (
              <button
                key={item.label}
                type="button"
                onClick={() => navigate(item.path)}
                aria-current={active ? 'page' : undefined}
                className={`tap-44 min-h-[44px] min-w-[44px] flex flex-col items-center justify-center gap-0.5 rounded-xl transition-all px-2 py-1 ${
                  active ? 'text-cyan-600 font-black' : 'text-slate-400 hover:text-slate-600 font-bold'
                }`}
              >
                <item.icon className={`h-5 w-5 ${active ? 'text-cyan-600 scale-110' : 'text-slate-400'} transition-transform`} />
                <span className="text-[8px] uppercase tracking-wider text-center leading-tight whitespace-nowrap">{item.label}</span>
              </button>
            );
        })}
      </nav>
    </div>
  );
}

function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <AppContent />
        <Toaster position="top-right" richColors theme="light" />
      </AuthProvider>
    </BrowserRouter>
  );
}

export default App;
