package com.livingframe.ai.tool;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.livingframe.business.dto.CsRankingView;
import com.livingframe.business.entity.BizUser;
import com.livingframe.business.entity.CsTicket;
import com.livingframe.business.mapper.BizUserMapper;
import com.livingframe.business.mapper.CsTicketMapper;
import com.livingframe.business.service.CsTicketService;
import com.livingframe.system.entity.SysBlacklist;
import com.livingframe.system.entity.SysRole;
import com.livingframe.system.mapper.SysBlacklistMapper;
import com.livingframe.system.mapper.SysRoleMapper;
import com.livingframe.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 提供给 AIChat / Agent 的只读统计工具。
 */
@Component
@RequiredArgsConstructor
public class SystemTools {

    private static final int ONLINE_WINDOW_MINUTES = 5;

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final BizUserMapper bizUserMapper;
    private final SysBlacklistMapper blacklistMapper;
    private final CsTicketMapper ticketMapper;
    private final CsTicketService ticketService;

    @Tool(description = "统计后台管理员账号数量")
    public String countAdminUsers() {
        return "后台管理员账号数量为 " + userMapper.selectCount(null);
    }

    @Tool(description = "列出系统中的角色编码")
    public String listRoleCodes() {
        String codes = roleMapper.selectList(null).stream()
                .map(SysRole::getCode)
                .limit(50)
                .collect(Collectors.joining(", "));
        return "系统角色编码：" + codes;
    }

    @Tool(description = "统计业务用户数量")
    public String countBusinessUsers() {
        return "业务用户数量为 " + bizUserMapper.selectCount(null);
    }

    @Tool(description = "统计门户当前在线用户数量（最近5分钟有心跳）")
    public String countOnlinePortalUsers() {
        Long count = bizUserMapper.selectCount(Wrappers.<BizUser>lambdaQuery()
                .eq(BizUser::getStatus, 1)
                .ge(BizUser::getLastActiveAt, LocalDateTime.now().minusMinutes(ONLINE_WINDOW_MINUTES)));
        return "门户当前在线用户数量为 " + (count == null ? 0 : count);
    }

    @Tool(description = "统计当前生效的黑名单记录数量")
    public String countActiveBlacklist() {
        Long count = blacklistMapper.selectCount(Wrappers.<SysBlacklist>lambdaQuery()
                .eq(SysBlacklist::getStatus, 1));
        return "当前生效的黑名单记录数量为 " + (count == null ? 0 : count);
    }

    @Tool(description = "统计当前待客服处理的工单数量（待派遣、已接单、处理中、待用户确认）")
    public String countPendingTickets() {
        Long count = ticketMapper.selectCount(Wrappers.<CsTicket>lambdaQuery()
                .in(CsTicket::getStatus, "PENDING", "ASSIGNED", "PROCESSING", "WAIT_CONFIRM"));
        return "当前待处理工单数量为 " + (count == null ? 0 : count);
    }

    @Tool(description = "统计已经归档完成的工单数量")
    public String countArchivedTickets() {
        Long count = ticketMapper.selectCount(Wrappers.<CsTicket>lambdaQuery()
                .eq(CsTicket::getStatus, "ARCHIVED"));
        return "已经归档完成的工单数量为 " + (count == null ? 0 : count);
    }

    @Tool(description = "查询客服排行榜、客服排名或客服业绩对比：按已完结工单数量排序，返回排名、客服姓名、服务类型、已处理工单数、平均评分和评价数")
    public String customerServiceRanking() {
        List<CsRankingView> ranking = ticketService.ranking();
        if (ranking.isEmpty()) {
            return "当前系统中还没有客服坐席记录，无法生成排行榜。";
        }
        StringBuilder table = new StringBuilder("客服排行榜（按已完结工单数量排序）：\n\n");
        table.append("| 排名 | 客服 | 服务类型 | 已处理工单 | 平均评分 | 评价数 |\n");
        table.append("| --- | --- | --- | --- | --- | --- |\n");
        for (CsRankingView item : ranking) {
            table.append("| ").append(item.rank())
                    .append(" | ").append(item.name())
                    .append(" | ").append("TECH".equals(item.serviceType()) ? "技术客服" : "聊天客服")
                    .append(" | ").append(item.processedCount())
                    .append(" | ").append(item.ratingCount() == 0 ? "-" : String.format("%.1f", item.averageRating()))
                    .append(" | ").append(item.ratingCount())
                    .append(" |\n");
        }
        return table.toString();
    }
}
