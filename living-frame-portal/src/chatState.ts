import { reactive } from 'vue'

export const chatState = reactive({
  open: false,
  targetTicketId: null,
  nonce: 0,
})

export function openChat(targetTicketId = null) {
  chatState.targetTicketId = targetTicketId
  chatState.open = true
  chatState.nonce += 1
}
