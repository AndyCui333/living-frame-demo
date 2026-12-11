package com.livingframe.business.dto;

import java.time.LocalDateTime;
import java.util.List;

public record CsTicketView(
        Long id,
        String ticketNo,
        String title,
        String content,
        String ticketType,
        String status,
        String portalUserName,
        Long assignedAgentId,
        String assignedAgentName,
        List<String> agentNames,
        boolean unread,
        Integer rating,
        String feedback,
        LocalDateTime assignedAt,
        LocalDateTime lastMessageAt,
        LocalDateTime closedAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        Integer queueAhead
) {
}
