<script setup lang="ts"></script>

<template>
  <div class="fresh-bg" aria-hidden="true">
    <div class="wash wash-a" />
    <div class="wash wash-b" />
    <div class="wash wash-c" />
    <div class="dot-grid" />
    <div class="spark spark-a" />
    <div class="spark spark-b" />
    <div class="spark spark-c" />
    <div class="spark spark-d" />
  </div>
</template>

<style scoped>
.fresh-bg {
  position: fixed;
  inset: 0;
  z-index: 0;
  overflow: hidden;
  pointer-events: none;
  background:
    linear-gradient(180deg, rgba(251, 254, 250, 0.2), rgba(245, 250, 245, 0.9) 78%, #f5faf5 100%),
    radial-gradient(ellipse at 50% 0%, #ffffff 0%, #f7fbf6 48%, #f1f8f2 100%);
}

.wash {
  position: absolute;
  border-radius: 50%;
  filter: blur(70px);
  opacity: 0.6;
  animation: float-slow 28s ease-in-out infinite;
}

.wash-a {
  width: 46vw;
  height: 46vw;
  left: -16vw;
  top: -10vh;
  background: rgba(116, 218, 178, 0.28);
}

.wash-b {
  width: 38vw;
  height: 38vw;
  right: -10vw;
  top: 8vh;
  background: rgba(255, 190, 150, 0.22);
  animation-delay: -9s;
}

.wash-c {
  width: 44vw;
  height: 44vw;
  left: 30vw;
  bottom: -28vw;
  background: rgba(137, 194, 255, 0.16);
  animation-delay: -16s;
}

.dot-grid {
  position: absolute;
  inset: 0;
  opacity: 0.55;
  background-image: radial-gradient(rgba(58, 119, 88, 0.14) 1px, transparent 1px);
  background-size: 26px 26px;
  mask-image: radial-gradient(ellipse 78% 72% at 50% 30%, black 2%, transparent 76%);
}

.spark {
  position: absolute;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #7ed0b0;
  box-shadow: 0 0 0 5px rgba(126, 208, 176, 0.12);
  animation: pulse-glow 5s ease-in-out infinite;
}

.spark-a {
  left: 18%;
  top: 18%;
}

.spark-b {
  right: 24%;
  top: 34%;
  background: #ffbe88;
  box-shadow: 0 0 0 5px rgba(255, 190, 136, 0.13);
  animation-delay: -1.5s;
}

.spark-c {
  left: 29%;
  bottom: 17%;
  background: #8ab9ff;
  box-shadow: 0 0 0 5px rgba(138, 185, 255, 0.12);
  animation-delay: -3s;
}

.spark-d {
  right: 12%;
  bottom: 31%;
  animation-delay: -4s;
}

@media (max-width: 760px) {
  .dot-grid {
    background-size: 20px 20px;
  }
}
</style>
