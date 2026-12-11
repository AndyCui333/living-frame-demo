package com.livingframe.business.service;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.livingframe.business.config.CsAiProperties;
import com.livingframe.business.config.CsProperties;
import com.livingframe.business.dto.CsAgentView;
import com.livingframe.business.dto.CsMessageView;
import com.livingframe.business.dto.CsOnlineInbox;
import com.livingframe.business.dto.CsRankingView;
import com.livingframe.business.dto.CsTicketDetail;
import com.livingframe.business.dto.CsTicketView;
import com.livingframe.business.entity.BizUser;
import com.livingframe.business.entity.CsAgentProfile;
import com.livingframe.business.entity.CsTicket;
import com.livingframe.business.entity.CsTicketMessage;
import com.livingframe.business.mapper.BizUserMapper;
import com.livingframe.business.mapper.CsTicketMapper;
import com.livingframe.business.mapper.CsTicketMessageMapper;
import com.livingframe.common.context.LoginUserContext;
import com.livingframe.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class CsTicketService {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_ASSIGNED = "ASSIGNED";
    public static final String STATUS_PROCESSING = "PROCESSING";
    public static final String STATUS_WAIT_CONFIRM = "WAIT_CONFIRM";
    public static final String STATUS_ARCHIVED = "ARCHIVED";
    public static final String STATUS_AI = "AI_SERVING";

    private static final String SENDER_PORTAL = "PORTAL";
    private static final String SENDER_AI = "AI";
    private static final String AI_NAME = "智能客服";
    private static final String AI_FALLBACK_REPLY =
            "智能客服暂时无法响应，你可以连续回复两次「人工」转接人工客服。";
    private static final String ESCALATE_TIP = "已收到你的诉求，正在为你转接人工客服。";

    private static final String PORTAL_CLOSE_TIP = "你已结束本次对话。";
    private static final String SENDER_AGENT = "AGENT";
    /** 用户没有评价时，本次对话按 3 分计入客服评分。 */
    private static final int DEFAULT_RATING = 3;

    private final CsTicketMapper ticketMapper;
    private final CsTicketMessageMapper messageMapper;
    private final BizUserMapper bizUserMapper;
    private final CsAgentService agentService;
    private final BizNotificationService notificationService;
    private final ChatPresenceService chatPresenceService;
    private final CsAiProperties aiProperties;
    private final CsAiChatClient aiChatClient;
    private final CsProperties csProperties;

    /**
     * 门户聊天入口：2 分钟内且有进行中的工单时继续，否则自动创建新的聊天工单。
     * 新工单永远是 CHAT 类型；技术工单只能由聊天客服转接产生。
     */
    @Transactional(rollbackFor = Exception.class)
    public CsTicketDetail chat(Long portalUserId, Long ticketId, String content, String ticketType) {
        CsTicket existing = resolveActiveTicket(portalUserId, ticketId);
        if (existing != null) {
            insertMessage(existing.getId(), SENDER_PORTAL, portalUserId, content.trim());
            existing.setLastMessageAt(LocalDateTime.now());
            ticketMapper.updateById(existing);
            return detail(existing);
        }
        CsTicket ticket = new CsTicket()
                .setTicketNo(nextTicketNo())
                .setPortalUserId(portalUserId)
                .setTitle(titleFrom(content))
                .setContent(content.trim())
                .setTicketType("CHAT")
                .setStatus(STATUS_PENDING)
                .setLastMessageAt(LocalDateTime.now());
        ticketMapper.insert(ticket);
        insertMessage(ticket.getId(), SENDER_PORTAL, portalUserId, content.trim());
        assignRandom(ticket);
        return detail(ticket);
    }

    /**
     * 门户 AI 接待入口：默认由本地模型答复，只有连续多次要求人工时才随机派单。
     * 调用模型期间不持有数据库事务，避免慢模型拖垮连接池。
     */
    public CsTicketDetail aiChat(Long portalUserId, Long ticketId, String content) {
        CsTicket ticket = resolveActiveTicket(portalUserId, ticketId);
        if (ticket == null) {
            ticket = new CsTicket()
                    .setTicketNo(nextTicketNo())
                    .setPortalUserId(portalUserId)
                    .setTitle(titleFrom(content))
                    .setContent(content.trim())
                    .setTicketType("CHAT")
                    .setStatus(STATUS_AI)
                    .setLastMessageAt(LocalDateTime.now());
            ticketMapper.insert(ticket);
        }
        insertMessage(ticket.getId(), SENDER_PORTAL, portalUserId, content.trim());
        ticket.setLastMessageAt(LocalDateTime.now());
        ticketMapper.updateById(ticket);
        return handleAiTurn(ticket);
    }

    private CsTicketDetail handleAiTurn(CsTicket ticket) {
        if (!STATUS_AI.equals(ticket.getStatus())) {
            return detail(ticket);
        }
        if (shouldEscalate(ticket.getId())) {
            ticket.setStatus(STATUS_PENDING).setLastMessageAt(LocalDateTime.now());
            ticketMapper.updateById(ticket);
            insertMessage(ticket.getId(), "SYSTEM", null, ESCALATE_TIP);
            assignRandom(ticket);
            return detail(ticket);
        }

        String reply;
        try {
            reply = aiChatClient.reply(recentAiContext(ticket.getId()));
        } catch (Exception ex) {
            log.warn("门户智能客服调用失败: ticketId={}", ticket.getId(), ex);
            reply = AI_FALLBACK_REPLY;
        }
        insertMessage(ticket.getId(), SENDER_AI, null, reply);
        ticket.setLastMessageAt(LocalDateTime.now());
        ticketMapper.updateById(ticket);
        return detail(ticket);
    }

    /**
     * 定位可继续对话的会话；指定会话已结束时返回 null，由调用方新建。
     */
    private CsTicket resolveActiveTicket(Long portalUserId, Long ticketId) {
        CsTicket existing;
        if (ticketId != null) {
            existing = ticketMapper.selectById(ticketId);
            if (existing != null && !existing.getPortalUserId().equals(portalUserId)) {
                throw new BusinessException("工单不存在或无权访问");
            }
        } else {
            // 未结束的会话优先复用，避免同一个用户产生多个并行会话
            existing = ticketMapper.selectOne(Wrappers.<CsTicket>lambdaQuery()
                    .eq(CsTicket::getPortalUserId, portalUserId)
                    .ne(CsTicket::getStatus, STATUS_ARCHIVED)
                    .orderByDesc(CsTicket::getUpdatedAt)
                    .orderByDesc(CsTicket::getId)
                    .last("LIMIT 1"));
        }
        if (existing == null || STATUS_ARCHIVED.equals(existing.getStatus())) {
            return null;
        }
        return existing;
    }

    private boolean shouldEscalate(Long ticketId) {
        int threshold = Math.max(1, aiProperties.getEscalateThreshold());
        List<CsTicketMessage> recent = messageMapper.selectList(Wrappers.<CsTicketMessage>lambdaQuery()
                .eq(CsTicketMessage::getTicketId, ticketId)
                .eq(CsTicketMessage::getSenderType, SENDER_PORTAL)
                .orderByDesc(CsTicketMessage::getId)
                .last("LIMIT " + threshold));
        if (recent.size() < threshold) {
            return false;
        }
        return recent.stream().allMatch(message -> containsHumanKeyword(message.getContent()));
    }

    private boolean containsHumanKeyword(String content) {
        if (StrUtil.isBlank(content)) {
            return false;
        }
        String text = content.toLowerCase();
        return aiProperties.getHumanKeywords().stream()
                .filter(StrUtil::isNotBlank)
                .map(keyword -> keyword.trim().toLowerCase())
                .anyMatch(text::contains);
    }

    private List<CsTicketMessage> recentAiContext(Long ticketId) {
        List<CsTicketMessage> messages = messageMapper.selectList(Wrappers.<CsTicketMessage>lambdaQuery()
                .eq(CsTicketMessage::getTicketId, ticketId)
                .in(CsTicketMessage::getSenderType, List.of(SENDER_PORTAL, SENDER_AI))
                .orderByDesc(CsTicketMessage::getId)
                .last("LIMIT " + Math.max(1, aiProperties.getHistoryLimit())));
        List<CsTicketMessage> ordered = new ArrayList<>(messages);
        Collections.reverse(ordered);
        return ordered;
    }

    public List<CsTicketView> listPortalTickets(Long portalUserId) {
        return ticketMapper.selectList(Wrappers.<CsTicket>lambdaQuery()
                        .eq(CsTicket::getPortalUserId, portalUserId)
                        .orderByDesc(CsTicket::getUpdatedAt)
                        .orderByDesc(CsTicket::getId))
                .stream().map(this::toView).toList();
    }

    /**
     * 门户用户的全部对话，按时间正序返回，客户端在同一个对话框里向上滑动即可回看。
     */
    public List<CsTicketDetail> listPortalConversations(Long portalUserId) {
        List<CsTicket> tickets = ticketMapper.selectList(Wrappers.<CsTicket>lambdaQuery()
                .eq(CsTicket::getPortalUserId, portalUserId)
                .orderByAsc(CsTicket::getCreatedAt)
                .orderByAsc(CsTicket::getId));
        if (tickets.isEmpty()) {
            return List.of();
        }
        Map<Long, List<CsTicketMessage>> messagesByTicket = new HashMap<>();
        for (CsTicketMessage message : messageMapper.selectList(Wrappers.<CsTicketMessage>lambdaQuery()
                .in(CsTicketMessage::getTicketId, tickets.stream().map(CsTicket::getId).toList())
                .orderByAsc(CsTicketMessage::getId))) {
            messagesByTicket.computeIfAbsent(message.getTicketId(), key -> new ArrayList<>())
                    .add(message);
        }
        return tickets.stream()
                .map(ticket -> {
                    List<CsTicketMessage> messages = messagesByTicket.getOrDefault(ticket.getId(), List.of());
                    return new CsTicketDetail(
                            toView(ticket, agentNames(ticket.getAssignedAgentId(), messages)),
                            messages.stream().map(this::toMessageView).toList());
                })
                .toList();
    }

    public CsTicketDetail detailForPortal(Long portalUserId, Long ticketId) {
        CsTicket ticket = requirePortalTicket(portalUserId, ticketId);
        return detail(ticket);
    }

    @Transactional(rollbackFor = Exception.class)
    public CsMessageView portalMessage(Long portalUserId, Long ticketId, String content) {
        CsTicket ticket = requirePortalTicket(portalUserId, ticketId);
        if (STATUS_ARCHIVED.equals(ticket.getStatus())) {
            throw new BusinessException("该工单已结束，请发起新工单");
        }
        CsTicketMessage message = insertMessage(ticketId, "PORTAL", portalUserId, content.trim());
        ticket.setLastMessageAt(LocalDateTime.now());
        ticketMapper.updateById(ticket);
        return toMessageView(message);
    }

    @Transactional(rollbackFor = Exception.class)
    public void feedback(Long portalUserId, Long ticketId, Integer rating, String feedback) {
        CsTicket ticket = requirePortalTicket(portalUserId, ticketId);
        if (!STATUS_ARCHIVED.equals(ticket.getStatus())) {
            throw new BusinessException("工单归档后才能评价");
        }
        if (ticket.getRating() != null) {
            throw new BusinessException("该工单已评价");
        }
        ticket.setRating(rating).setFeedback(StrUtil.trimToEmpty(feedback));
        ticketMapper.updateById(ticket);
    }

    /**
     * 所有客服都能看到全部用户的会话记录，但只有接单客服会收到提醒并可以操作。
     * scope=OPEN 只看进行中的会话，scope=CLOSED 只看已结束产生的工单。
     */
    public List<CsTicketView> listAgentTickets(Long agentUserId, String serviceType, String scope) {
        if (!LoginUserContext.require().isSuperAdmin()) {
            requireAgent(agentUserId);
        }
        var wrapper = Wrappers.<CsTicket>lambdaQuery()
                .orderByDesc(CsTicket::getUpdatedAt)
                .orderByDesc(CsTicket::getId);
        if (StrUtil.isNotBlank(serviceType)) {
            wrapper.eq(CsTicket::getTicketType, serviceType);
        }
        if ("OPEN".equalsIgnoreCase(scope)) {
            wrapper.ne(CsTicket::getStatus, STATUS_ARCHIVED);
        } else if ("CLOSED".equalsIgnoreCase(scope)) {
            wrapper.eq(CsTicket::getStatus, STATUS_ARCHIVED);
        }
        return ticketMapper.selectList(wrapper).stream().map(this::toView).toList();
    }

    public CsTicketDetail detailForAgent(Long agentUserId, Long ticketId) {
        return detail(requireExisting(ticketId));
    }

    @Transactional(rollbackFor = Exception.class)
    public void markRead(Long agentUserId, Long ticketId) {
        CsTicket ticket = requireExisting(ticketId);
        if (!agentUserId.equals(ticket.getAssignedAgentId())) {
            return;
        }
        ticket.setAgentReadAt(LocalDateTime.now());
        ticketMapper.updateById(ticket);
        chatPresenceService.touchAgent(agentUserId, ticketId);
    }

    public void leaveAgentTicket(Long agentUserId) {
        chatPresenceService.leaveAgent(agentUserId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void markPortalRead(Long portalUserId, Long ticketId) {
        requirePortalTicket(portalUserId, ticketId);
        chatPresenceService.touchPortal(portalUserId, ticketId);
        notificationService.markTargetRead(portalUserId, "CS_TICKET", ticketId);
    }

    public void leavePortalTicket(Long portalUserId) {
        chatPresenceService.leavePortal(portalUserId);
    }

    @Transactional(rollbackFor = Exception.class)
    public CsMessageView agentReply(Long agentUserId, Long ticketId, String content) {
        CsTicket ticket = requireOperatorTicket(agentUserId, ticketId);
        if (STATUS_ARCHIVED.equals(ticket.getStatus())) {
            throw new BusinessException("工单已结束");
        }
        CsTicketMessage message = insertMessage(ticketId, SENDER_AGENT, agentUserId, content.trim());
        ticket.setLastMessageAt(LocalDateTime.now());
        ticket.setAgentReadAt(LocalDateTime.now());
        if (STATUS_ASSIGNED.equals(ticket.getStatus())) {
            ticket.setStatus(STATUS_PROCESSING);
        }
        ticketMapper.updateById(ticket);
        if (!chatPresenceService.isPortalViewing(ticket.getPortalUserId(), ticketId)) {
            notificationService.create(
                    ticket.getPortalUserId(),
                    "CS_MESSAGE",
                    "客服回复",
                    agentService.agentName(agentUserId) + "：" + content.trim(),
                    "CS_TICKET",
                    ticketId);
        }
        return toMessageView(message);
    }

    @Transactional(rollbackFor = Exception.class)
    public void dispatch(Long ticketId) {
        CsTicket ticket = requireExisting(ticketId);
        if (!STATUS_PENDING.equals(ticket.getStatus())) {
            throw new BusinessException("只有待派遣工单可以派遣");
        }
        assignRandom(ticket);
        if (STATUS_PENDING.equals(ticket.getStatus())) {
            throw new BusinessException("当前没有可接入的在线客服");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void transfer(Long operatorUserId, Long ticketId, Long targetAgentId) {
        CsTicket ticket = requireOperatorTicket(operatorUserId, ticketId);
        if (STATUS_ARCHIVED.equals(ticket.getStatus())) {
            throw new BusinessException("已归档工单不能转接，请发起新工单");
        }
        CsAgentProfile target = agentService.findByUserId(targetAgentId);
        if (target == null) {
            throw new BusinessException("目标客服不存在");
        }
        if ("TECH".equals(ticket.getTicketType()) && !"TECH".equals(target.getServiceType())) {
            throw new BusinessException("技术工单只能转接给技术客服");
        }
        if (!agentService.isOnlineAgent(target)) {
            throw new BusinessException("目标客服当前不在线");
        }
        if (agentService.activeCount(targetAgentId) >= CsAgentService.MAX_CONCURRENT) {
            throw new BusinessException("目标客服会话已满，请选择其他客服");
        }
        if (targetAgentId.equals(ticket.getAssignedAgentId())) {
            throw new BusinessException("该工单已经由目标客服处理");
        }
        if (ticket.getAssignedAgentId() != null) {
            CsAgentProfile old = agentService.findByUserId(ticket.getAssignedAgentId());
            if (old != null) {
                agentService.clearCurrentTicket(old, ticketId);
            }
        }
        boolean escalate = "CHAT".equals(ticket.getTicketType()) && "TECH".equals(target.getServiceType());
        if (escalate) {
            ticket.setTicketType("TECH");
        }
        agentService.setCurrentTicket(target, ticketId);
        ticket.setAssignedAgentId(targetAgentId)
                .setAssignedAt(LocalDateTime.now())
                .setAgentReadAt(null)
                .setLastMessageAt(LocalDateTime.now())
                .setStatus(STATUS_ASSIGNED);
        ticketMapper.updateById(ticket);
        insertMessage(ticketId, "SYSTEM", operatorUserId,
                escalate ? "工单已升级并转接给技术客服 " + agentService.agentName(targetAgentId)
                        : "工单已转接给 " + agentService.agentName(targetAgentId));
    }

    @Transactional(rollbackFor = Exception.class)
    public void closeByPortal(Long portalUserId, Long ticketId) {
        CsTicket ticket = requirePortalTicket(portalUserId, ticketId);
        if (STATUS_ARCHIVED.equals(ticket.getStatus())) {
            throw new BusinessException("该工单已结束");
        }
        archive(ticket, portalUserId, PORTAL_CLOSE_TIP);
    }

    private void archive(CsTicket ticket, Long operatorUserId, String notice) {
        if (ticket.getAssignedAgentId() != null) {
            CsAgentProfile profile = agentService.findByUserId(ticket.getAssignedAgentId());
            if (profile != null) {
                agentService.clearCurrentTicket(profile, ticket.getId());
            }
        }
        ticket.setStatus(STATUS_ARCHIVED).setClosedAt(LocalDateTime.now());
        ticketMapper.updateById(ticket);
        insertMessage(ticket.getId(), "SYSTEM", operatorUserId, notice);
    }

    /**
     * 坐席空出名额时，按排队顺序把待接单工单派给在线坐席。
     */
    public void assignQueue() {
        List<CsTicket> waiting = ticketMapper.selectList(Wrappers.<CsTicket>lambdaQuery()
                .eq(CsTicket::getStatus, STATUS_PENDING)
                .orderByAsc(CsTicket::getCreatedAt)
                .orderByAsc(CsTicket::getId));
        for (CsTicket ticket : waiting) {
            CsAgentProfile agent = agentService.findAvailableOnline(ticket.getTicketType());
            if (agent != null) {
                assignTo(ticket, agent, "工单已自动派遣给 " + agentService.agentName(agent.getUserId()));
            }
        }
    }

    /**
     * 对方已回复、用户超过配置分钟数未回复时自动结束对话。
     */
    public void closeIdleTickets() {
        int minutes = Math.max(1, csProperties.getIdleCloseMinutes());
        List<CsTicket> candidates = ticketMapper.selectList(Wrappers.<CsTicket>lambdaQuery()
                .in(CsTicket::getStatus, List.of(
                        STATUS_AI, STATUS_PENDING, STATUS_ASSIGNED, STATUS_PROCESSING, STATUS_WAIT_CONFIRM))
                .lt(CsTicket::getLastMessageAt, LocalDateTime.now().minusMinutes(minutes)));
        for (CsTicket ticket : candidates) {
            CsTicketMessage last = messageMapper.selectOne(Wrappers.<CsTicketMessage>lambdaQuery()
                    .eq(CsTicketMessage::getTicketId, ticket.getId())
                    .orderByDesc(CsTicketMessage::getId)
                    .last("LIMIT 1"));
            if (last == null || SENDER_PORTAL.equals(last.getSenderType())) {
                continue;
            }
            archive(ticket, null, "超过 " + minutes + " 分钟未收到你的回复，本次对话已自动结束。");
        }
    }

    public CsOnlineInbox onlineInbox(Long agentUserId) {
        CsAgentProfile profile = requireAgent(agentUserId);
        int activeCount = agentService.activeCount(agentUserId);
        Long activeTicketId = chatPresenceService.activeAgentTicket(agentUserId);
        var query = Wrappers.<CsTicket>lambdaQuery()
                .eq(CsTicket::getAssignedAgentId, agentUserId)
                .in(CsTicket::getStatus, List.of(STATUS_ASSIGNED, STATUS_PROCESSING, STATUS_WAIT_CONFIRM))
                .and(w -> w.isNull(CsTicket::getAgentReadAt)
                        .or().apply("last_message_at > agent_read_at"))
                .orderByAsc(CsTicket::getLastMessageAt);
        if (activeTicketId != null) {
            query.ne(CsTicket::getId, activeTicketId);
        }
        List<CsTicket> unread = ticketMapper.selectList(query);
        List<CsTicketView> views = unread.stream().map(this::toView).toList();
        return new CsOnlineInbox(
                activeCount,
                CsAgentService.MAX_CONCURRENT,
                views.size(),
                views.isEmpty() ? null : views.get(0).id(),
                views);
    }

    /**
     * 一次评价覆盖本次对话里所有参与过的客服；用户没有评价的对话按 3 分计入。
     */
    public List<CsRankingView> ranking() {
        List<CsAgentView> agents = agentService.listAgents(null);
        List<CsTicket> archived = ticketMapper.selectList(Wrappers.<CsTicket>lambdaQuery()
                .eq(CsTicket::getStatus, STATUS_ARCHIVED));
        Map<Long, Set<Long>> participants = new HashMap<>();
        if (!archived.isEmpty()) {
            List<CsTicketMessage> replies = messageMapper.selectList(Wrappers.<CsTicketMessage>lambdaQuery()
                    .eq(CsTicketMessage::getSenderType, SENDER_AGENT)
                    .in(CsTicketMessage::getTicketId, archived.stream().map(CsTicket::getId).toList()));
            for (CsTicketMessage reply : replies) {
                if (reply.getSenderId() != null) {
                    participants.computeIfAbsent(reply.getTicketId(), key -> new LinkedHashSet<>())
                            .add(reply.getSenderId());
                }
            }
        }

        Map<Long, Integer> processedByAgent = new HashMap<>();
        Map<Long, Integer> scoreTotalByAgent = new HashMap<>();
        Map<Long, Integer> ratedByAgent = new HashMap<>();
        for (CsTicket ticket : archived) {
            Set<Long> agentIds = participants.computeIfAbsent(ticket.getId(), key -> new LinkedHashSet<>());
            if (ticket.getAssignedAgentId() != null) {
                agentIds.add(ticket.getAssignedAgentId());
            }
            int score = ticket.getRating() == null ? DEFAULT_RATING : ticket.getRating();
            for (Long agentId : agentIds) {
                processedByAgent.merge(agentId, 1, Integer::sum);
                scoreTotalByAgent.merge(agentId, score, Integer::sum);
                if (ticket.getRating() != null) {
                    ratedByAgent.merge(agentId, 1, Integer::sum);
                }
            }
        }

        List<RankRecord> records = new ArrayList<>();
        for (CsAgentView agent : agents) {
            int processed = processedByAgent.getOrDefault(agent.userId(), 0);
            double average = processed == 0 ? 0 : scoreTotalByAgent.getOrDefault(agent.userId(), 0) * 1.0 / processed;
            records.add(new RankRecord(agent, processed, average, ratedByAgent.getOrDefault(agent.userId(), 0)));
        }
        records.sort(Comparator
                .comparingLong(RankRecord::processedCount).reversed()
                .thenComparing(Comparator.comparingDouble(RankRecord::averageRating).reversed())
                .thenComparing(record -> record.agent().name()));
        List<CsRankingView> result = new ArrayList<>();
        for (int i = 0; i < records.size(); i++) {
            RankRecord record = records.get(i);
            result.add(new CsRankingView(
                    i + 1,
                    record.agent().userId(),
                    record.agent().name(),
                    record.agent().serviceType(),
                    record.processedCount(),
                    Math.round(record.averageRating() * 10.0) / 10.0,
                    record.ratingCount()));
        }
        return result;
    }

    /**
     * 只派给在线且未满员的坐席；没有就排队等待，由 assignQueue 在有人空出名额时接手。
     */
    private void assignRandom(CsTicket ticket) {
        CsAgentProfile online = agentService.findAvailableOnline(ticket.getTicketType());
        if (online != null) {
            assignTo(ticket, online, "工单已自动派遣给 " + agentService.agentName(online.getUserId()));
            return;
        }
        ticket.setStatus(STATUS_PENDING);
        ticketMapper.updateById(ticket);
        Integer ahead = queueAhead(ticket);
        String reason = agentService.hasOnlineAgents(ticket.getTicketType())
                ? "当前在线客服繁忙" : "当前暂无在线客服";
        insertMessage(ticket.getId(), "SYSTEM", null, ahead == null || ahead == 0
                ? reason + "，已为你排队，客服空出名额后会立即为你接入。"
                : reason + "，已为你排队，前面还有 " + ahead + " 人。");
    }

    private Integer queueAhead(CsTicket ticket) {
        if (!STATUS_PENDING.equals(ticket.getStatus())) {
            return null;
        }
        LocalDateTime createdAt = ticket.getCreatedAt();
        Long count = ticketMapper.selectCount(Wrappers.<CsTicket>lambdaQuery()
                .eq(CsTicket::getStatus, STATUS_PENDING)
                .eq(CsTicket::getTicketType, ticket.getTicketType())
                .lt(CsTicket::getCreatedAt, createdAt));
        if (count == null) {
            return 0;
        }
        long sameTime = ticketMapper.selectCount(Wrappers.<CsTicket>lambdaQuery()
                .eq(CsTicket::getStatus, STATUS_PENDING)
                .eq(CsTicket::getTicketType, ticket.getTicketType())
                .eq(CsTicket::getCreatedAt, createdAt)
                .lt(CsTicket::getId, ticket.getId()));
        return (int) (count + sameTime);
    }

    private void assignTo(CsTicket ticket, CsAgentProfile agent, String notice) {
        agentService.setCurrentTicket(agent, ticket.getId());
        ticket.setAssignedAgentId(agent.getUserId())
                .setAssignedAt(LocalDateTime.now())
                .setAgentReadAt(null)
                .setLastMessageAt(LocalDateTime.now())
                .setStatus(STATUS_ASSIGNED);
        ticketMapper.updateById(ticket);
        insertMessage(ticket.getId(), "SYSTEM", null, notice);
    }

    private CsTicketDetail detail(CsTicket ticket) {
        List<CsTicketMessage> messages = messageMapper.selectList(Wrappers.<CsTicketMessage>lambdaQuery()
                .eq(CsTicketMessage::getTicketId, ticket.getId())
                .orderByAsc(CsTicketMessage::getId));
        return new CsTicketDetail(
                toView(ticket, agentNames(ticket.getAssignedAgentId(), messages)),
                messages.stream().map(this::toMessageView).toList());
    }

    private CsTicketView toView(CsTicket ticket) {
        List<CsTicketMessage> replies = messageMapper.selectList(Wrappers.<CsTicketMessage>lambdaQuery()
                .eq(CsTicketMessage::getTicketId, ticket.getId())
                .eq(CsTicketMessage::getSenderType, SENDER_AGENT));
        return toView(ticket, agentNames(ticket.getAssignedAgentId(), replies));
    }

    private CsTicketView toView(CsTicket ticket, List<String> agentNames) {
        BizUser portalUser = bizUserMapper.selectById(ticket.getPortalUserId());
        String portalName = portalUser == null ? "门户用户"
                : StrUtil.blankToDefault(portalUser.getNickname(), portalUser.getUsername());
        boolean unread = ticket.getAssignedAgentId() != null
                && (ticket.getAgentReadAt() == null
                || (ticket.getLastMessageAt() != null && ticket.getLastMessageAt().isAfter(ticket.getAgentReadAt())));
        return new CsTicketView(
                ticket.getId(),
                ticket.getTicketNo(),
                ticket.getTitle(),
                ticket.getContent(),
                ticket.getTicketType(),
                ticket.getStatus(),
                portalName,
                ticket.getAssignedAgentId(),
                agentService.agentName(ticket.getAssignedAgentId()),
                agentNames,
                unread,
                ticket.getRating(),
                ticket.getFeedback(),
                ticket.getAssignedAt(),
                ticket.getLastMessageAt(),
                ticket.getClosedAt(),
                ticket.getCreatedAt(),
                ticket.getUpdatedAt(),
                queueAhead(ticket));
    }

    /**
     * 本次对话里参与过的全部客服：接单客服加上所有回复过的客服。
     */
    private List<String> agentNames(Long assignedAgentId, List<CsTicketMessage> messages) {
        Set<Long> agentIds = new LinkedHashSet<>();
        if (assignedAgentId != null) {
            agentIds.add(assignedAgentId);
        }
        for (CsTicketMessage message : messages) {
            if (SENDER_AGENT.equals(message.getSenderType()) && message.getSenderId() != null) {
                agentIds.add(message.getSenderId());
            }
        }
        return agentIds.stream().map(agentService::agentName).toList();
    }

    private CsMessageView toMessageView(CsTicketMessage message) {
        String name;
        if (SENDER_PORTAL.equals(message.getSenderType())) {
            BizUser user = bizUserMapper.selectById(message.getSenderId());
            name = user == null ? "门户用户" : StrUtil.blankToDefault(user.getNickname(), user.getUsername());
        } else if (SENDER_AI.equals(message.getSenderType())) {
            name = AI_NAME;
        } else if (SENDER_AGENT.equals(message.getSenderType())) {
            name = agentService.agentName(message.getSenderId());
        } else {
            name = "系统";
        }
        return new CsMessageView(
                message.getId(), message.getSenderType(), name,
                message.getContent(), message.getCreatedAt());
    }

    private CsTicketMessage insertMessage(Long ticketId, String senderType, Long senderId, String content) {
        CsTicketMessage message = new CsTicketMessage()
                .setTicketId(ticketId)
                .setSenderType(senderType)
                .setSenderId(senderId)
                .setContent(content);
        messageMapper.insert(message);
        return message;
    }

    private CsTicket requirePortalTicket(Long portalUserId, Long ticketId) {
        CsTicket ticket = requireExisting(ticketId);
        if (!ticket.getPortalUserId().equals(portalUserId)) {
            throw new BusinessException("工单不存在或无权访问");
        }
        return ticket;
    }

    private CsAgentProfile requireAgent(Long agentUserId) {
        CsAgentProfile profile = agentService.findByUserId(agentUserId);
        if (profile == null) {
            throw new BusinessException("当前账号不是客服坐席");
        }
        return profile;
    }

    private CsTicket requireOperatorTicket(Long operatorUserId, Long ticketId) {
        CsTicket ticket = requireExisting(ticketId);
        boolean superAdmin = LoginUserContext.require().isSuperAdmin();
        if (!superAdmin && !operatorUserId.equals(ticket.getAssignedAgentId())) {
            throw new BusinessException("只有接单客服可以执行该操作");
        }
        return ticket;
    }

    private CsTicket requireExisting(Long ticketId) {
        CsTicket ticket = ticketMapper.selectById(ticketId);
        if (ticket == null) {
            throw new BusinessException("工单不存在");
        }
        return ticket;
    }

    private String nextTicketNo() {
        String date = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        return "CS" + date + IdUtil.fastSimpleUUID().substring(0, 6).toUpperCase();
    }

    private String titleFrom(String content) {
        String title = content.replaceAll("\\s+", " ").trim();
        return title.length() > 40 ? title.substring(0, 40) + "…" : title;
    }

    private record RankRecord(CsAgentView agent, long processedCount, double averageRating, long ratingCount) {
    }
}
