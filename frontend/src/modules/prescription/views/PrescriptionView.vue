<script setup lang="ts">
import Workspace from './Workspace.vue'
defineProps<{encounterId:string}>()
</script>

<template><Workspace :key="encounterId" :id="encounterId"/></template>
