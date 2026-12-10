import { create } from 'zustand';
import { fetchBackendHealth, HealthData } from '../services/api';

interface AppState {
  backendStatus: 'checking' | 'up' | 'unreachable';
  healthData: HealthData | null;
  checkHealth: () => Promise<void>;
}

export const useAppStore = create<AppState>((set) => ({
  backendStatus: 'checking',
  healthData: null,
  checkHealth: async () => {
    set({ backendStatus: 'checking' });
    try {
      const res = await fetchBackendHealth();
      set({
        backendStatus: res.success ? 'up' : 'unreachable',
        healthData: res.data,
      });
    } catch {
      set({ backendStatus: 'unreachable', healthData: null });
    }
  },
}));
