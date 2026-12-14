<script setup lang="ts">
defineProps<{ name: string }>()
</script>

<template>
  <svg class="portal-icon" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor"
       stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
    <g v-if="name === 'FOOD'">
      <path d="M3 3v5a4 4 0 0 0 8 0V3M7 3v18M18 14v7" />
      <ellipse cx="18" cy="8.5" rx="3.5" ry="5.5" />
    </g>
    <g v-else-if="name === 'RETAIL'">
      <path d="M2 3h3l3 13h11l3-10H6" />
      <path d="M7 7h14l-2 8H9Z" fill="currentColor" stroke="none" opacity=".36" />
      <circle cx="10" cy="20" r="1" /><circle cx="18" cy="20" r="1" />
    </g>
    <g v-else-if="name === 'LIFE'">
      <path d="M2 20h20M12 4v2" />
      <path d="M2 17a10 10 0 0 1 20 0Z" fill="currentColor" stroke="none" />
      <path d="m6 14 1-2" stroke="white" opacity=".8" />
    </g>
    <path v-else-if="name === 'FASHION'" d="m1 7 6-4 2 1a4 4 0 0 0 6 0l2-1 6 4-2 5-3-1v10H6V11l-3 1Z" fill="currentColor" stroke="none" />
    <g v-else-if="name === 'HOME'" fill="currentColor" stroke="none">
      <path d="M4 10V7q0-3 3-3h10q3 0 3 3v3q-3 0-3 4H7q0-4-3-4Z" />
      <path d="M1 13a2.5 2.5 0 0 1 5 0v2h12v-2a2.5 2.5 0 0 1 5 0v6h-2v2h-2v-2H5v2H3v-2H1Z" />
    </g>
    <g v-else-if="name === 'EDU'" fill="currentColor" stroke="none">
      <path d="m0 8 12-5 12 5-12 5ZM5 12l7 3 7-3v6q-7 5-14 0Z" />
      <path d="M22 9v7" stroke="currentColor" stroke-width="1.6" />
    </g>
    <g v-else-if="name === 'chart'" fill="currentColor" stroke="none">
      <rect x="2" y="12" width="5" height="9" rx="2" />
      <rect x="9.5" y="3" width="5" height="18" rx="2" />
      <rect x="17" y="8" width="5" height="13" rx="2" />
    </g>
    <path v-else-if="name === 'logout'" d="M11 4H5a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h6m-1-8h11m-4-4 4 4-4 4" />
    <path v-else-if="name === 'pitch'" fill="currentColor" stroke="none" d="M7 7H4q-2 0-2 2v5q0 2 2 2h3zm2 0q6-1 10-5v19q-4-4-10-5zm12 2q4 2.5 0 5zM5 17l2 5h4l-2-5z" />
    <g v-else-if="name === 'copy'">
      <rect x="8" y="3" width="13" height="15" rx="2" /><path d="M5 7H3v14h13" />
    </g>
    <g v-else-if="name === 'qr'">
      <path d="M2 2h7v7H2zm13 0h7v7h-7zM2 15h7v7H2zm13 0v2h3v5h4m0-7v3m-7 4h.1" />
      <path d="M5.5 5.5h.1m13 0h.1m-13.2 13h.1" />
    </g>
    <path v-else-if="name === 'back'" d="M20 12H4m7-7-7 7 7 7" />
    <path v-else-if="name === 'refresh'" d="M20 4v6h-6m6 0a8 8 0 1 0-1 7" />
    <path v-else-if="name === 'check'" d="m5 12 5 5 9-10" stroke-width="3" />
    <path v-else-if="name === 'close'" d="m5 5 14 14M19 5 5 19" />
    <path v-else-if="name === 'shield'" d="M12 2q4 3 9 4-1 12-9 16Q4 18 3 6q5-1 9-4Zm-4 9 3 3 5-5" />
    <g v-else-if="name === 'records'">
      <rect x="4" y="2.5" width="16" height="19" rx="3" /><path d="M8 8h8m-8 4h8m-8 4h5" />
    </g>
    <g v-else-if="name === 'people' || name === 'person-add'" fill="currentColor" stroke="none">
      <circle cx="9" cy="8" r="4.5" /><path d="M1 21a8 8 0 0 1 16 0Z" />
      <path v-if="name === 'people'" opacity=".7" d="M15 5a4 4 0 1 1 0 7q3-4 0-7Zm0 8a8 8 0 0 1 8 8h-5q0-5-3-8Z" />
      <path v-else d="M19 9v8m-4-4h8" stroke="currentColor" />
    </g>
    <g v-else-if="name === 'chat'" fill="currentColor" stroke="none">
      <path fill-rule="evenodd" d="M2 15Q-2 7 5 3q8-4 13 4-9 0-10 10H6l-4 2 1-3Zm3-7a1 1 0 1 0 2 0 1 1 0 1 0-2 0Zm6 0a1 1 0 1 0 2 0 1 1 0 1 0-2 0Z" />
      <path fill-rule="evenodd" d="M21 19q6-5-1-9-6-4-10 3-3 8 8 7l4 2Zm-8-5a1 1 0 1 0 2 0 1 1 0 1 0-2 0Zm5 0a1 1 0 1 0 2 0 1 1 0 1 0-2 0Z" />
    </g>
    <g v-else fill="currentColor" stroke="none">
      <rect x="2" y="2" width="9" height="9" rx="2.5" />
      <rect x="13" y="2" width="9" height="9" rx="2.5" opacity=".75" />
      <rect x="2" y="13" width="9" height="9" rx="2.5" opacity=".75" />
      <rect x="13" y="13" width="9" height="9" rx="2.5" />
    </g>
  </svg>
</template>
