import {
  CodeExtractionItem,
  DetectedUrlType,
  HistoryItem,
  LibraryItem,
  PlaylistVideoItem,
  QueueJob,
  TranscriptVideoResult,
} from '../types/nextube';

export const THUMBNAILS = {
  code1:
    'https://images.unsplash.com/photo-1738255654134-1877cb984a8f?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3Nzg4Nzd8MHwxfHNlYXJjaHwxfHxwcm9ncmFtbWluZyUyMGNvZGUlMjBzY3JlZW4lMjBkYXJrJTIwbGFwdG9wfGVufDF8fHx8MTc5NDk1NzkyOHww&ixlib=rb-4.1.0&q=80&w=1080',
  code2:
    'https://images.unsplash.com/photo-1760670399462-f5e479452c27?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3Nzg4Nzd8MHwxfHNlYXJjaHwyfHxwcm9ncmFtbWluZyUyMGNvZGUlMjBzY3JlZW4lMjBkYXJrJTIwbGFwdG9wfGVufDF8fHx8MTc5NDk1NzkyOHww&ixlib=rb-4.1.0&q=80&w=1080',
  desk1:
    'https://images.unsplash.com/photo-1610563166150-b34df4f3bcd6?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3Nzg4Nzd8MHwxfHNlYXJjaHwxfHxzb2Z0d2FyZSUyMGRldmVsb3BlciUyMGRlc2slMjBtb25pdG9yJTIwbmVvbnxlbnwxfHx8fDE3OTQ5NTc5Mjh8MA&ixlib=rb-4.1.0&q=80&w=1080',
  desk2:
    'https://images.unsplash.com/photo-1607799279861-4dd421887fb3?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3Nzg4Nzd8MHwxfHNlYXJjaHwyfHxzb2Z0d2FyZSUyMGRldmVsb3BlciUyMGRlc2slMjBtb25pdG9yJTIwbmVvbnxlbnwxfHx8fDE3OTQ5NTc5Mjh8MA&ixlib=rb-4.1.0&q=80&w=1080',
  monitors:
    'https://images.unsplash.com/photo-1534972195531-d756b9bfa9f2?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3Nzg4Nzd8MHwxfHNlYXJjaHwzfHxzb2Z0d2FyZSUyMGRldmVsb3BlciUyMGRlc2slMjBtb25pdG9yJTIwbmVvbnxlbnwxfHx8fDE3OTQ5NTc5Mjh8MA&ixlib=rb-4.1.0&q=80&w=1080',
  keyboard:
    'https://images.unsplash.com/photo-1571171637578-41bc2dd41cd2?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3Nzg4Nzd8MHwxfHNlYXJjaHw1fHxzb2Z0d2FyZSUyMGRldmVsb3BlciUyMGRlc2slMjBtb25pdG9yJTIwbmVvbnxlbnwxfHx8fDE3OTQ5NTc5Mjh8MA&ixlib=rb-4.1.0&q=80&w=1080',
  audio:
    'https://images.unsplash.com/photo-1619551964399-dad708b59b8b?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3Nzg4Nzd8MHwxfHNlYXJjaHw1fHxwcm9ncmFtbWluZyUyMGNvZGUlMjBzY3JlZW4lMjBkYXJrJTIwbGFwdG9wfGVufDF8fHx8MTc5NDk1NzkyOHww&ixlib=rb-4.1.0&q=80&w=1080',
  avatar:
    'https://images.unsplash.com/photo-1571059315340-08a148d5c412?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3Nzg4Nzd8MHwxfHNlYXJjaHwxfHxkZXZlbG9wZXIlMjBwb3J0cmFpdCUyMHN0dWRpbyUyMG1pbmltYWx8ZW58MXx8fHwxNzk0OTU3OTI5fDA&ixlib=rb-4.1.0&q=80&w=1080',
};

export function detectYoutubeUrlType(url: string): DetectedUrlType {
  const trimmed = url.trim().toLowerCase();
  if (!trimmed) return 'unknown';
  if (trimmed.includes('list=') || trimmed.includes('/playlist')) return 'playlist';
  if (trimmed.includes('/@') || trimmed.includes('/channel/') || trimmed.includes('/c/')) {
    return 'channel';
  }
  if (trimmed.includes('watch?v=') || trimmed.includes('youtu.be/') || trimmed.includes('/shorts/')) {
    return 'video';
  }
  return 'unknown';
}

export const SAMPLE_PLAYLIST_URL =
  'https://www.youtube.com/playlist?list=PLZPZq0r_RZOMhCAyywfnYLlrjiVOkdAI1';

export const SAMPLE_PLAYLIST_VIDEOS: PlaylistVideoItem[] = [
  {
    id: 'v1',
    index: 1,
    title: '01. Java Full Course Setup & JDK 21',
    duration: '14:22',
    publishedAt: '2025-01-08',
    sizeEstimate: '184 MB',
    hasCaptions: true,
    alreadyDownloaded: true,
    thumbnail: THUMBNAILS.code1,
  },
  {
    id: 'v2',
    index: 2,
    title: '02. Variables, Primitives & Memory Layout',
    duration: '18:05',
    publishedAt: '2025-01-10',
    sizeEstimate: '231 MB',
    hasCaptions: true,
    thumbnail: THUMBNAILS.desk1,
  },
  {
    id: 'v3',
    index: 3,
    title: '03. Object-Oriented Programming & Inheritance',
    duration: '26:40',
    publishedAt: '2025-01-12',
    sizeEstimate: '342 MB',
    hasCaptions: true,
    thumbnail: THUMBNAILS.code2,
  },
  {
    id: 'v4',
    index: 4,
    title: '04. Generics, Collections & Streams API',
    duration: '31:18',
    publishedAt: '2025-01-15',
    sizeEstimate: '410 MB',
    hasCaptions: true,
    thumbnail: THUMBNAILS.monitors,
  },
  {
    id: 'v5',
    index: 5,
    title: '05. Multithreading & Virtual Threads (Project Loom)',
    duration: '24:51',
    publishedAt: '2025-01-18',
    sizeEstimate: '318 MB',
    hasCaptions: false,
    thumbnail: THUMBNAILS.desk2,
  },
  {
    id: 'v6',
    index: 6,
    title: 'Java 21 Pattern Matching in 60 Seconds #shorts',
    duration: '00:58',
    publishedAt: '2025-01-20',
    sizeEstimate: '14 MB',
    hasCaptions: true,
    isShort: true,
    thumbnail: THUMBNAILS.keyboard,
  },
  {
    id: 'v7',
    index: 7,
    title: 'Live Q&A: Building a CLI Tool in Java',
    duration: '54:12',
    publishedAt: '2025-01-22',
    sizeEstimate: '690 MB',
    hasCaptions: true,
    isLive: true,
    thumbnail: THUMBNAILS.code1,
  },
];

export const INITIAL_QUEUE_JOBS: QueueJob[] = [
  {
    id: 'job-101',
    title: 'Bro Code / Java Masterclass (Ep 01–04)',
    sourceType: 'Playlist',
    sourceUrl: SAMPLE_PLAYLIST_URL,
    formatLabel: '1080p MP4 + EN Subtitles',
    progress: 68,
    speed: '14.8 MB/s',
    eta: '00:34',
    state: 'running',
    createdAt: '2m ago',
    thumbnail: THUMBNAILS.code1,
    logs: [
      '[nextube] Resolving playlist PLZPZq0r_RZOMhCAyywfnYLlrjiVOkdAI1 (4 items)',
      '[yt-dlp] Extracting video info: 03. Object-Oriented Programming & Inheritance',
      '[download] Destination: Library / Bro Code / Java / 03-oop-inheritance.mp4',
      '[download]  68.2% of 342.00MiB at 14.80MiB/s ETA 00:34',
    ],
  },
  {
    id: 'job-102',
    title: 'NeetCode 150 — Dynamic Programming Transcripts',
    sourceType: 'Transcript',
    sourceUrl: 'https://www.youtube.com/playlist?list=PLot-Xpze53lcvx_tjrr_m2lgD2NsRHlNO',
    formatLabel: 'Markdown (.md) + Timestamps',
    progress: 100,
    speed: '—',
    eta: 'Done',
    state: 'completed',
    createdAt: '18m ago',
    thumbnail: THUMBNAILS.desk2,
    logs: [
      '[transcripts] Fetching captions (priority: en, en-US)',
      '[transcripts] 18/18 transcripts cached -> combined_dp_notes.md',
      '[done] Saved 142 KB to Library / NeetCode / DP /',
    ],
  },
  {
    id: 'job-103',
    title: 'MIT 6.006 — Lecture 12: Dijkstra & Bellman-Ford',
    sourceType: 'Video',
    sourceUrl: 'https://www.youtube.com/watch?v=CHvQ3q_gJ7E',
    formatLabel: '720p MP4 + Chapters',
    progress: 41,
    speed: '0 B/s',
    eta: 'Paused',
    state: 'paused',
    createdAt: '31m ago',
    thumbnail: THUMBNAILS.monitors,
    logs: [
      '[yt-dlp] Downloading format 136+140',
      '[download] Paused by user at 41.0%',
    ],
  },
  {
    id: 'job-104',
    title: 'Fireship — Rust in 100 Seconds (Audio Extract)',
    sourceType: 'Convert',
    sourceUrl: 'https://www.youtube.com/watch?v=5C_HPTJg5ek',
    formatLabel: 'MP3 320kbps',
    progress: 0,
    speed: '—',
    eta: 'Waiting',
    state: 'queued',
    createdAt: '35m ago',
    thumbnail: THUMBNAILS.audio,
    logs: ['[queue] Waiting for available ffmpeg worker slot #2'],
  },
  {
    id: 'job-105',
    title: 'Private Member Stream: Advanced LLVM Passes',
    sourceType: 'Video',
    sourceUrl: 'https://www.youtube.com/watch?v=9xLLVM_fail',
    formatLabel: 'Best MP4',
    progress: 12,
    speed: '—',
    eta: 'Failed',
    state: 'failed',
    failureReason: 'HTTP 403 Forbidden: YouTube refused the request. This stream may need a signed-in session.',
    failureFix: 'Retry in a few minutes, or upload a cookies.txt in Settings for member-only streams.',
    createdAt: '1h ago',
    thumbnail: THUMBNAILS.keyboard,
    logs: [
      '[yt-dlp] ERROR: unable to download video data: HTTP Error 403: Forbidden',
      '[nextube] Tip: Retry later or upload a fresh cookies.txt in Settings',
    ],
  },
];

export const INITIAL_LIBRARY_ITEMS: LibraryItem[] = [
  {
    id: 'lib-1',
    title: '01. Java Full Course Setup & JDK 21',
    channel: 'Bro Code',
    folder: 'Bro Code / Java',
    thumbnail: THUMBNAILS.code1,
    types: ['Video', 'Subtitles', 'Transcript', 'Code'],
    size: '192 MB',
    sizeMb: 192,
    date: 'Today, 10:14',
    duration: '14:22',
    files: [
      { name: '01-java-setup.mp4', type: 'Video', size: '184 MB' },
      { name: '01-java-setup.en.vtt', type: 'Subtitles', size: '64 KB' },
      { name: '01-java-setup.md', type: 'Transcript', size: '28 KB' },
      { name: 'Main.java', type: 'Code', size: '1.8 KB' },
    ],
  },
  {
    id: 'lib-2',
    title: '02. Variables, Primitives & Memory Layout',
    channel: 'Bro Code',
    folder: 'Bro Code / Java',
    thumbnail: THUMBNAILS.desk1,
    types: ['Video', 'Subtitles', 'Code'],
    size: '234 MB',
    sizeMb: 234,
    date: 'Yesterday',
    duration: '18:05',
    files: [
      { name: '02-variables.mp4', type: 'Video', size: '231 MB' },
      { name: '02-variables.en.srt', type: 'Subtitles', size: '48 KB' },
      { name: 'VariablesDemo.java', type: 'Code', size: '2.4 KB' },
    ],
  },
  {
    id: 'lib-3',
    title: 'TypeScript Generics Deep Dive',
    channel: 'Fireship',
    folder: 'Fireship / TypeScript',
    thumbnail: THUMBNAILS.code2,
    types: ['Video', 'Transcript', 'Code'],
    size: '118 MB',
    sizeMb: 118,
    date: 'Feb 18',
    duration: '09:48',
    files: [
      { name: 'ts-generics.mp4', type: 'Video', size: '116 MB' },
      { name: 'ts-generics.md', type: 'Transcript', size: '19 KB' },
      { name: 'generics.ts', type: 'Code', size: '3.1 KB' },
    ],
  },
  {
    id: 'lib-4',
    title: 'Dynamic Programming Patterns (Audio Notes)',
    channel: 'NeetCode',
    folder: 'NeetCode / Algorithms',
    thumbnail: THUMBNAILS.audio,
    types: ['Audio', 'Transcript'],
    size: '46 MB',
    sizeMb: 46,
    date: 'Feb 16',
    duration: '34:10',
    files: [
      { name: 'dp-patterns.mp3', type: 'Audio', size: '45.8 MB' },
      { name: 'dp-patterns.md', type: 'Transcript', size: '62 KB' },
    ],
  },
  {
    id: 'lib-5',
    title: 'MIT 6.006 — Graph Search & BFS',
    channel: 'MIT OpenCourseWare',
    folder: 'MIT OCW / Algorithms',
    thumbnail: THUMBNAILS.monitors,
    types: ['Video', 'Subtitles', 'Transcript'],
    size: '512 MB',
    sizeMb: 512,
    date: 'Feb 12',
    duration: '49:30',
    files: [
      { name: 'lecture-09-bfs.mp4', type: 'Video', size: '510 MB' },
      { name: 'lecture-09-bfs.en.vtt', type: 'Subtitles', size: '112 KB' },
      { name: 'lecture-09-bfs.txt', type: 'Transcript', size: '94 KB' },
    ],
  },
  {
    id: 'lib-6',
    title: 'C++ Smart Pointers & RAII',
    channel: 'The Cherno',
    folder: 'The Cherno / C++',
    thumbnail: THUMBNAILS.desk2,
    types: ['Video', 'Code'],
    size: '275 MB',
    sizeMb: 275,
    date: 'Feb 09',
    duration: '22:14',
    files: [
      { name: 'smart-pointers.mp4', type: 'Video', size: '274 MB' },
      { name: 'smart_ptr.cpp', type: 'Code', size: '4.2 KB' },
    ],
  },
];

export const MOCK_TRANSCRIPT_RESULTS: TranscriptVideoResult[] = [
  {
    id: 'tr-1',
    title: '01. Java Full Course Setup & JDK 21',
    duration: '14:22',
    language: 'en',
    status: 'ok',
    wordCount: 2140,
    cues: [
      {
        time: '00:00',
        seconds: 0,
        text: 'Welcome back everyone. Today we are installing JDK 21 LTS and configuring IntelliJ IDEA for fast iteration.',
      },
      {
        time: '00:24',
        seconds: 24,
        text: 'First, verify your existing Java runtime in the terminal by running java --version.',
      },
      {
        time: '01:08',
        seconds: 68,
        text: 'Notice how JDK 21 introduces unnamed classes and instance main methods for quicker prototyping.',
      },
      {
        time: '02:15',
        seconds: 135,
        text: 'Let us create our first package com.nextube.demo and compile it with javac.',
      },
      {
        time: '03:42',
        seconds: 222,
        text: 'If you hit a PATH mismatch on macOS or Linux, export JAVA_HOME inside your .zshrc profile.',
      },
      {
        time: '05:10',
        seconds: 310,
        text: 'Next we will inspect bytecode with javap -c Main.class so you understand what the JVM actually executes.',
      },
    ],
  },
  {
    id: 'tr-2',
    title: '02. Variables, Primitives & Memory Layout',
    duration: '18:05',
    language: 'en-US',
    status: 'cached',
    wordCount: 2890,
    cues: [
      {
        time: '00:00',
        seconds: 0,
        text: 'Primitives live directly on the stack frame, whereas object references point to allocations on the heap.',
      },
      {
        time: '01:12',
        seconds: 72,
        text: 'An int is 32-bit signed, a long is 64-bit signed, and always append L to long literals.',
      },
    ],
  },
  {
    id: 'tr-3',
    title: '05. Multithreading & Virtual Threads',
    duration: '24:51',
    language: '—',
    status: 'no captions',
    wordCount: 0,
    cues: [],
  },
  {
    id: 'tr-4',
    title: '06. Rate Limited Lecture Mirror',
    duration: '19:40',
    language: 'en',
    status: 'blocked',
    wordCount: 0,
    cues: [],
  },
  {
    id: 'tr-5',
    title: '07. Security Exploitation Lab (Age Gate)',
    duration: '28:11',
    language: 'en',
    status: 'age restricted',
    wordCount: 0,
    cues: [],
  },
  {
    id: 'tr-6',
    title: '08. Deleted / Private Stream',
    duration: '00:00',
    language: '—',
    status: 'error',
    wordCount: 0,
    cues: [],
  },
];

export const MOCK_CODE_ITEMS: CodeExtractionItem[] = [
  {
    id: 'code-1',
    videoTitle: '03. Object-Oriented Programming & Inheritance',
    duration: '26:40',
    language: 'Java',
    fileName: 'VehicleHierarchy.java',
    source: 'Pinned comment',
    descriptionFallback:
      'In this episode we model a Vehicle base class with sealed subclasses Car and Motorcycle.',
    githubRepo: {
      name: 'brocode-dev/java-21-course-snippets',
      url: 'https://github.com/brocode-dev/java-21-course-snippets',
      stars: '4.2k',
      description: 'All starter & completed Java 21 modules from episodes 01–12',
    },
    code: `package com.nextube.oop;

public sealed class Vehicle permits Car, Motorcycle {
    protected final String model;
    protected int speedKmh;

    public Vehicle(String model) {
        this.model = model;
        this.speedKmh = 0;
    }

    public void accelerate(int delta) {
        this.speedKmh = Math.max(0, this.speedKmh + delta);
        System.out.printf("%s cruising at %d km/h%n", model, speedKmh);
    }
}

final class Car extends Vehicle {
    public Car(String model) { super(model); }
}`,
  },
  {
    id: 'code-2',
    videoTitle: '04. Generics, Collections & Streams API',
    duration: '31:18',
    language: 'Java',
    fileName: 'StreamPipeline.java',
    source: 'Description',
    descriptionFallback: 'Stream pipeline filtering top learners by completion rate.',
    githubRepo: {
      name: 'nextube-examples/streams-cheatsheet',
      url: 'https://github.com/nextube-examples/streams-cheatsheet',
      stars: '1.1k',
      description: 'Runnable Maven project for Java Streams & Collectors',
    },
    code: `import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class StreamPipeline {
    record Lesson(String topic, int minutes, boolean completed) {}

    public static void main(String[] args) {
        var lessons = List.of(
            new Lesson("Generics", 31, true),
            new Lesson("Streams", 28, true),
            new Lesson("Loom", 25, false)
        );

        Map<Boolean, Integer> totalByStatus = lessons.stream()
            .collect(Collectors.groupingBy(
                Lesson::completed,
                Collectors.summingInt(Lesson::minutes)
            ));

        System.out.println(totalByStatus);
    }
}`,
  },
  {
    id: 'code-3',
    videoTitle: 'NeetCode: Sliding Window Maximum (Python)',
    duration: '15:04',
    language: 'Python',
    fileName: 'sliding_window_max.py',
    source: 'Uploader comment',
    descriptionFallback: 'Monotonic deque O(n) solution for LeetCode 239.',
    code: `from collections import deque
from typing import List

def maxSlidingWindow(nums: List[int], k: int) -> List[int]:
    output: List[int] = []
    q: deque[int] = deque()  # stores indices
    left = 0

    for right, val in enumerate(nums):
        while q and nums[q[-1]] < val:
            q.pop()
        q.append(right)

        if left > q[0]:
            q.popleft()

        if (right + 1) >= k:
            output.append(nums[q[0]])
            left += 1

    return output`,
  },
  {
    id: 'code-4',
    videoTitle: '05. Multithreading & Virtual Threads (Whiteboard)',
    duration: '24:51',
    language: 'Java',
    fileName: 'notes.txt',
    source: null,
    descriptionFallback:
      'Live coding session without pasted snippets in description or comments. Timestamps: 00:00 Intro, 04:15 Platform vs Virtual Threads, 12:30 StructuredTaskScope, 21:00 Benchmarks.',
    code: '',
  },
];

export const INITIAL_HISTORY: HistoryItem[] = [
  {
    id: 'hist-1',
    title: 'NeetCode 150 — Dynamic Programming Transcripts',
    action: 'Transcript',
    status: 'completed',
    date: '2025-02-20 10:04',
    sourceUrl: 'https://www.youtube.com/playlist?list=PLot-Xpze53lcvx_tjrr_m2lgD2NsRHlNO',
    details: '18 files · Markdown (.md) · 142 KB',
  },
  {
    id: 'hist-2',
    title: 'Bro Code — Java Full Course (Ep 01–02)',
    action: 'Download',
    status: 'completed',
    date: '2025-02-19 21:42',
    sourceUrl: SAMPLE_PLAYLIST_URL,
    details: '2 videos · 1080p MP4 + EN VTT · 426 MB',
  },
  {
    id: 'hist-3',
    title: 'Fireship — TypeScript Generics Code Extract',
    action: 'Code Extract',
    status: 'completed',
    date: '2025-02-18 16:15',
    sourceUrl: 'https://www.youtube.com/watch?v=ts-generics',
    details: '3 files + 1 GitHub repo · TypeScript',
  },
  {
    id: 'hist-4',
    title: 'Private Member Stream: Advanced LLVM Passes',
    action: 'Download',
    status: 'failed',
    date: '2025-02-18 14:02',
    sourceUrl: 'https://www.youtube.com/watch?v=9xLLVM_fail',
    details: 'HTTP 403 Forbidden (missing cookies.txt)',
  },
  {
    id: 'hist-5',
    title: 'MIT 6.006 — Graph Search Audio Extraction',
    action: 'Convert',
    status: 'completed',
    date: '2025-02-16 09:30',
    sourceUrl: 'https://www.youtube.com/watch?v=mit-6006-bfs',
    details: 'MP4 → MP3 192kbps · 46 MB',
  },
];
