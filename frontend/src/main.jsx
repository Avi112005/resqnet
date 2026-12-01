import React from 'react';
import ReactDOM from 'react-dom/client';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { AuthProvider, Protected } from './auth.jsx';
import { Shell } from './components/ui.jsx';
import Admin from './pages/Admin.jsx';
import Allocations from './pages/Allocations.jsx';
import ChangePassword from './pages/ChangePassword.jsx';
import Dashboard from './pages/Dashboard.jsx';
import IncidentDetail from './pages/IncidentDetail.jsx';
import Incidents from './pages/Incidents.jsx';
import Inventory from './pages/Inventory.jsx';
import Login from './pages/Login.jsx';
import Report from './pages/Report.jsx';
import './styles.css';

ReactDOM.createRoot(document.getElementById('root')).render(
  <React.StrictMode>
    <BrowserRouter>
      <AuthProvider>
        <Routes>
          <Route path="/login" element={<Login />} />
          <Route path="/change-password" element={<ChangePassword />} />
          <Route element={<Protected><Shell /></Protected>}>
            <Route index element={<Dashboard />} />
            <Route path="report" element={<Report />} />
            <Route path="incidents" element={<Incidents />} />
            <Route path="incidents/:id" element={<IncidentDetail />} />
            <Route path="inventory" element={<Protected admin><Inventory /></Protected>} />
            <Route path="allocations" element={<Protected admin><Allocations /></Protected>} />
            <Route path="admin" element={<Protected admin><Admin /></Protected>} />
          </Route>
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </AuthProvider>
    </BrowserRouter>
  </React.StrictMode>,
);
