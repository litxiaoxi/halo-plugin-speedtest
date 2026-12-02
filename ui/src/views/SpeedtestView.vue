<template>
  <div class="speedtest-console">
    <iframe
      class="speedtest-frame"
      src="/speedtest/console?embed=1"
      title="网络测速"
      allow="clipboard-write"
    />
  </div>
</template>

<style scoped>
.speedtest-console {
  height: calc(100dvh - 3.5rem);
  min-height: 620px;
  overflow: hidden;
}

.speedtest-frame {
  display: block;
  width: 100%;
  height: 100%;
  border: 0;
  background: transparent;
}
</style>