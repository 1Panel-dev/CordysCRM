<template>
  <svg
    class="ai-chat-icon"
    :class="{ 'ai-chat-icon--floating': floating }"
    :width="floating ? '100%' : size"
    :height="floating ? '100%' : size"
    :viewBox="floating ? '0 0 48 48' : '7 7 35 35'"
    aria-hidden="true"
    focusable="false"
  >
    <defs>
      <linearGradient :id="id" x1="0" y1="0" x2="0.7" y2="1">
        <stop :stop-color="floating ? 'var(--text-n10)' : 'var(--primary-2)'" />
        <stop offset="0.4" :stop-color="floating ? 'var(--text-n10)' : 'var(--primary-8)'" />
        <stop offset="1" :stop-color="floating ? 'var(--primary-6)' : 'var(--info-blue)'" />
      </linearGradient>
      <linearGradient v-if="floating" :id="`${id}-star`" x1="0" y1="0" x2="0.9" y2="1">
        <stop stop-color="var(--text-n10)" />
        <stop offset="0.5" stop-color="var(--success-4)" />
        <stop offset="1" stop-color="var(--success-2)" />
      </linearGradient>
    </defs>
    <path
      v-if="floating"
      d="M.61 29.4C12.1 42.7 41.8 31.6 46.06 14.53A24 24 0 0 1 .61 29.4Z"
      fill="var(--info-0)"
      opacity="0.24"
    />
    <path
      :fill="`url(#${id})`"
      d="M31.82 12.16a2.55 2.55 0 0 1-2.91 4.19c-1.51-1.02-3.25-1.58-5.4-1.58-5.17 0-9.25 3.92-9.25 8.98 0 2.2.78 4.28 2.14 5.81.46.53.62 1.14.5 1.84l-.41 2.37 3.53-1.49c.58-.25 1.07-.28 1.67-.16.59.12 1.28.18 1.97.18 2.03 0 3.79-.5 5.33-1.55a2.55 2.55 0 1 1 2.86 4.22c-2.43 1.65-5.01 2.43-8.29 2.43-.78 0-1.6-.05-2.39-.17l-7.96 2.77c-1.44.5-2.57-.42-2.31-1.97l1.02-6.06c-1.78-2.34-2.76-5.25-2.76-8.22 0-7.89 6.42-14.08 14.35-14.08 3.19 0 6.01.85 8.31 2.49Z"
    />
    <g transform="translate(33.55 23.62) scale(.84)">
      <path
        class="ai-chat-icon__star"
        :fill="floating ? `url(#${id}-star)` : 'var(--info-blue)'"
        d="M.94-6.94C1.85-3.28 3.28-1.85 6.94-.94 8-.67 8 .67 6.94.94 3.28 1.85 1.85 3.28.94 6.94.67 8-.67 8-.94 6.94-1.85 3.28-3.28 1.85-6.94.94-8 .67-8-.67-6.94-.94-3.28-1.85-1.85-3.28-.94-6.94-.67-8 .67-8 .94-6.94Z"
      />
    </g>
  </svg>
</template>

<script setup lang="ts">
  withDefaults(defineProps<{ floating?: boolean; size?: number }>(), { size: 24 });

  const id = useId();
</script>

<style scoped>
  .ai-chat-icon {
    display: block;
    flex-shrink: 0;
  }
  .ai-chat-icon--floating {
    border-radius: 50%;
    background: radial-gradient(ellipse 80% 85% at 17% 0%, var(--success-3), transparent 75%),
      linear-gradient(145deg, var(--primary-1), var(--primary-8) 36%, var(--info-blue) 95%);
    box-shadow: inset 0 1px 0 color-mix(in srgb, var(--text-n10) 36%, transparent),
      0 5px 13px -2px color-mix(in srgb, var(--primary-0) 28%, transparent),
      0 2px 3px color-mix(in srgb, var(--info-0) 9%, transparent);
  }
  @media (prefers-reduced-motion: no-preference) {
    .ai-chat-icon--floating {
      transition: transform 150ms ease-out;
    }
    :active > .ai-chat-icon--floating {
      transform: scale(0.95);
    }
    :focus-visible > .ai-chat-icon--floating .ai-chat-icon__star {
      animation: star-glint 540ms cubic-bezier(0.25, 0.58, 0.28, 1);
    }
    @media (hover: hover) {
      .ai-chat-icon--floating:hover .ai-chat-icon__star {
        animation: star-glint 540ms cubic-bezier(0.25, 0.58, 0.28, 1);
      }
    }
  }
  @keyframes star-glint {
    22% {
      transform: rotate(-22deg) scale(0.75);
    }
    59% {
      transform: rotate(19deg) scale(1.1);
    }
    82% {
      transform: rotate(-3deg) scale(0.98);
    }
  }
</style>
