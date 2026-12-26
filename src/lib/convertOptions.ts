import type { CreateJobPayload } from '../types/nextube';

/** Files with these endings can be converted (the server checks again). */
const MEDIA_EXTENSIONS = new Set([
  'mp4', 'mkv', 'webm', 'mov', 'avi', 'flv', 'm4v', 'mpg', 'mpeg', '3gp',
  'm4a', 'mp3', 'opus', 'ogg', 'oga', 'wav', 'flac', 'aac', 'wma',
]);

/** The same endings for the file picker. */
export const MEDIA_ACCEPT = [...MEDIA_EXTENSIONS].map((e) => `.${e}`).join(',');

export function isMediaFile(name: string): boolean {
  const dot = name.lastIndexOf('.');
  return dot > 0 && MEDIA_EXTENSIONS.has(name.slice(dot + 1).toLowerCase());
}

export const CONVERT_FORMATS = [
  { value: 'mp3', label: 'MP3', audio: true },
  { value: 'm4a', label: 'M4A', audio: true },
  { value: 'mp4', label: 'MP4', audio: false },
  { value: 'webm', label: 'WebM', audio: false },
] as const;

export const AUDIO_KBPS = [96, 128, 160, 192, 256, 320] as const;

export const VIDEO_QUALITIES = [
  { value: 'high', label: 'High' },
  { value: 'balanced', label: 'Balanced' },
  { value: 'compact', label: 'Compact' },
] as const;

/** What the Convert screen holds when the person presses "Add to queue". */
export interface ConvertFormState {
  /** The finished job whose files are converted. */
  sourceJob: { id: string; url: string; title: string };
  /** Paths of the ticked files, relative to that job's folder. */
  files: string[];
  format: string;
  audioKbps: number;
  videoQuality: string;
}

export function isAudioFormat(format: string): boolean {
  return CONVERT_FORMATS.some((f) => f.value === format && f.audio);
}

/** About how much one minute of sound takes, in MB (an audio file's size follows its length). */
export function audioMegabytesPerMinute(kbps: number): number {
  return Math.round(((kbps * 60) / 8 / 1024) * 10) / 10;
}

/** Builds the request for a convert job. The server snaps the bitrate to its list and checks every file. */
export function buildConvertPayload(form: ConvertFormState): CreateJobPayload {
  const known = CONVERT_FORMATS.some((f) => f.value === form.format);
  return {
    type: 'convert',
    url: form.sourceJob.url,
    title: form.sourceJob.title,
    sourceJobId: form.sourceJob.id,
    files: form.files,
    convert: {
      format: known ? form.format : 'mp3',
      audioKbps: form.audioKbps,
      videoQuality: VIDEO_QUALITIES.some((q) => q.value === form.videoQuality) ? form.videoQuality : 'balanced',
    },
  };
}
