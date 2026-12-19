import { useEffect } from 'react';
import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { WelcomePage } from './pages/WelcomePage';
import { RegisterPage } from './pages/RegisterPage';
import { VerifyOtpPage } from './pages/VerifyOtpPage';
import { LoginPage } from './pages/LoginPage';
import { ForgotPasswordPage } from './pages/ForgotPasswordPage';
import { ResetPasswordPage } from './pages/ResetPasswordPage';
import { DashboardPage } from './pages/DashboardPage';
import { ProfilePage } from './pages/ProfilePage';
import { SessionsPage } from './pages/SessionsPage';
import { ContactsPage } from './pages/ContactsPage';
import { RespondInvitationPage } from './pages/RespondInvitationPage';
import { JourneyPage } from './pages/JourneyPage';
import { JourneyHistoryPage } from './pages/JourneyHistoryPage';
import { SosPage } from './pages/SosPage';
import { SafetyObservationsPage } from './pages/SafetyObservationsPage';
import { NotificationsPage } from './pages/NotificationsPage';
import { RecipientSharePage } from './pages/RecipientSharePage';
import { ProtectedRoute } from './components/ProtectedRoute';
import { initializeWebSession } from './services/api';

export function App() {
  useEffect(() => {
    void initializeWebSession();
  }, []);

  return (
    <BrowserRouter>
      <Routes>
        <Route path="/" element={<WelcomePage />} />
        <Route path="/register" element={<RegisterPage />} />
        <Route path="/verify-otp" element={<VerifyOtpPage />} />
        <Route path="/login" element={<LoginPage />} />
        <Route path="/forgot-password" element={<ForgotPasswordPage />} />
        <Route path="/reset-password" element={<ResetPasswordPage />} />
        <Route path="/contacts/invite/respond" element={<RespondInvitationPage />} />
        <Route path="/share/:token" element={<RecipientSharePage />} />
        <Route path="/share" element={<RecipientSharePage />} />

        <Route element={<ProtectedRoute />}>
          <Route path="/dashboard" element={<DashboardPage />} />
          <Route path="/journeys" element={<JourneyPage />} />
          <Route path="/history" element={<JourneyHistoryPage />} />
          <Route path="/sos" element={<SosPage />} />
          <Route path="/safety" element={<SafetyObservationsPage />} />
          <Route path="/notifications" element={<NotificationsPage />} />
          <Route path="/contacts" element={<ContactsPage />} />
          <Route path="/profile" element={<ProfilePage />} />
          <Route path="/sessions" element={<SessionsPage />} />
        </Route>

        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </BrowserRouter>
  );
}

export default App;
