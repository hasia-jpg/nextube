import React, { useState } from 'react';
import { ArrowRight, CheckCircle2, Sparkles } from 'lucide-react';
import { LoginForm } from '../login-form';
import { Logo } from '../ui/Logo';
import { Button, Chip, Modal } from '../ui/Primitives';

interface AuthModalProps {
  open: boolean;
  onClose: () => void;
  onToast: (title: string, description?: string) => void;
}

export const AuthModal: React.FC<AuthModalProps> = ({ open, onClose: closeModal, onToast }) => {
  const [mode, setMode] = useState<'signin' | 'signup' | 'onboarding'>('signin');
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [step, setStep] = useState(1);
  const [tracks, setTracks] = useState<string[]>(['Java', 'Python', 'System Design']);

  const toggleTrack = (t: string) => {
    setTracks((prev) => (prev.includes(t) ? prev.filter((x) => x !== t) : [...prev, t]));
  };

  // Always reopen on the sign-in view.
  const onClose = () => {
    closeModal();
    setMode('signin');
    setStep(1);
  };

  return (
    <Modal
      open={open}
      onClose={onClose}
      title={
        mode === 'onboarding'
          ? `Welcome to NexTube (${step}/3)`
          : mode === 'signup'
            ? 'Create Developer Account'
            : 'Sign in to NexTube'
      }
      subtitle={
        mode === 'signup'
          ? 'Start building your offline study library.'
          : 'Sync playlists, transcript templates, and code extraction presets.'
      }
    >
      <div className="space-y-4">
        {mode === 'signin' ? (
          <LoginForm
            onLoginSubmit={(submittedEmail) => {
              onToast('Signed in', `Welcome back, ${submittedEmail}`);
              onClose();
            }}
            onSignUpClick={() => setMode('signup')}
          />
        ) : mode === 'signup' ? (
          <form
            onSubmit={(e) => {
              e.preventDefault();
              setMode('onboarding');
              setStep(1);
            }}
            className="space-y-3"
          >
            <div>
              <label htmlFor="signup-name" className="text-xs text-[var(--muted)] block mb-1">
                Name
              </label>
              <input
                id="signup-name"
                type="text"
                required
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder="Alex Developer"
                className="tn-input w-full px-3 py-2 text-sm"
              />
            </div>
            <div>
              <label htmlFor="signup-email" className="text-xs text-[var(--muted)] block mb-1">
                Email
              </label>
              <input
                id="signup-email"
                type="email"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="alex.dev@nextube.io"
                className="tn-input w-full px-3 py-2 text-sm"
              />
            </div>
            <div>
              <label htmlFor="signup-password" className="text-xs text-[var(--muted)] block mb-1">
                Password
              </label>
              <input
                id="signup-password"
                type="password"
                required
                minLength={8}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="At least 8 characters"
                className="tn-input w-full px-3 py-2 text-sm"
              />
            </div>
            <Button type="submit" className="w-full" size="lg">
              Create Account &amp; Continue
            </Button>
            <p className="text-center text-xs text-[var(--muted)]">
              Already have an account?{' '}
              <button
                type="button"
                onClick={() => setMode('signin')}
                className="font-medium text-[var(--accent)] underline-offset-4 hover:underline cursor-pointer"
              >
                Sign in
              </button>
            </p>
          </form>
        ) : (
          <div className="space-y-4">
            {step === 1 && (
              <div className="space-y-3">
                <Logo />
                <p className="text-xs text-[var(--muted)] leading-relaxed">
                  What are you currently learning? NexTube tailors default code extraction
                  languages and folder structures.
                </p>
                <div className="flex flex-wrap gap-1.5">
                  {['Java', 'Python', 'TypeScript', 'C++', 'Rust', 'System Design', 'DSA'].map(
                    (t) => (
                      <Chip key={t} selected={tracks.includes(t)} onClick={() => toggleTrack(t)}>
                        {t}
                      </Chip>
                    )
                  )}
                </div>
              </div>
            )}

            {step === 2 && (
              <div className="space-y-2.5 text-xs text-[var(--muted)]">
                <div className="p-3 rounded-xl bg-[var(--bg)] border border-[var(--border)]">
                  <div className="font-semibold text-[var(--text)] mb-1">Default Output Path</div>
                  <div className="font-mono text-[var(--accent)]">~/NexTube/Library/&#123;Channel&#125;/&#123;Playlist&#125;</div>
                </div>
                <div className="p-3 rounded-xl bg-[var(--bg)] border border-[var(--border)]">
                  <div className="font-semibold text-[var(--text)] mb-1">Local Toolchain Verified</div>
                  <div className="font-mono text-[var(--success)]">yt-dlp 2025.02 · ffmpeg 7.1.0 ready</div>
                </div>
              </div>
            )}

            {step === 3 && (
              <div className="p-4 rounded-xl bg-[var(--success)]/10 border border-[var(--success)]/30 text-center space-y-2">
                <CheckCircle2 className="w-8 h-8 text-[var(--success)] mx-auto" />
                <div className="text-sm font-semibold">Workspace Ready!</div>
                <p className="text-xs text-[var(--muted)]">
                  Paste any YouTube link in the top bar to download videos, transcripts, and code.
                </p>
              </div>
            )}

            <div className="flex items-center justify-between pt-2">
              <Button
                variant="ghost"
                size="sm"
                disabled={step === 1}
                onClick={() => setStep((s) => Math.max(1, s - 1))}
              >
                Back
              </Button>
              {step < 3 ? (
                <Button
                  size="sm"
                  icon={<ArrowRight className="w-3.5 h-3.5" />}
                  onClick={() => setStep((s) => s + 1)}
                >
                  Next
                </Button>
              ) : (
                <Button
                  size="sm"
                  icon={<Sparkles className="w-3.5 h-3.5" />}
                  onClick={() => {
                    onToast('Onboarding complete', `Configured ${tracks.length} learning tracks`);
                    onClose();
                  }}
                >
                  Finish
                </Button>
              )}
            </div>
          </div>
        )}
      </div>
    </Modal>
  );
};
