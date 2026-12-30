package cn.cordys.crm.agent.service;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.permission.PermissionUtils;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.constants.AgentFeedbackReason;
import cn.cordys.crm.agent.dto.AgentFeedbackQueryRequest;
import cn.cordys.crm.agent.dto.AgentFeedbackResponse;
import cn.cordys.crm.agent.mapper.ExtAgentFeedbackMapper;
import cn.cordys.crm.agent.mapper.ExtAgentFeedbackMapper.Row;
import com.github.pagehelper.PageHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * 只读查询当前组织的点踩记录。分页、计数和导出均以助手消息为单位。
 */
@Service
@RequiredArgsConstructor
public class AgentFeedbackService {

    private static final DateTimeFormatter EXPORT_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private final ExtAgentFeedbackMapper mapper;

    /**
     * 标题默认来自用户的首轮提问，无日志读取权限时，列表与导出都不查询标题。
     */
    public Pager<List<AgentFeedbackResponse>> page(AgentFeedbackQueryRequest request, String orgId) {
        boolean includeTitle = PermissionUtils.hasPermission(PermissionConstants.OPERATION_LOG_READ);
        var page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        var rows = mapper.page(request, orgId, includeTitle).stream()
                .map(row -> new AgentFeedbackResponse(row.id(), row.feedbackTime(), row.userName(),
                        AgentFeedbackReason.fromCodes(row.reasonCodes()), row.description(), row.modelName(),
                        row.conversationTitle()))
                .toList();
        return PageUtils.setPageInfo(page, rows);
    }

    /**
     * 按标签组合汇总后拆分计数。历史无标签反馈只计入总数，多选反馈在每个原因下各计一次。
     */
    public AgentFeedbackResponse.Stats stats(AgentFeedbackQueryRequest request, String orgId) {
        var counts = new EnumMap<AgentFeedbackReason, Long>(AgentFeedbackReason.class);
        for (var reason : AgentFeedbackReason.values()) {
            counts.put(reason, 0L);
        }
        long total = 0;
        for (var group : mapper.stats(request, orgId)) {
            total += group.count();
            for (var reason : AgentFeedbackReason.fromCodes(group.reasonCodes())) {
                counts.merge(reason, group.count(), Long::sum);
            }
        }
        return new AgentFeedbackResponse.Stats(total, counts);
    }

    /**
     * 仅按仍在点踩状态的助手消息 ID 定位同一轮问答，不开放按会话 ID 读取其他消息的入口。
     */
    public AgentFeedbackResponse.Detail getDetail(String id, String orgId) {
        var turn = mapper.detail(id, orgId);
        if (turn == null) {
            throw new GenericException(Translator.get("agent.feedback.not_exist"));
        }
        return AgentFeedbackText.extract(turn);
    }

    /**
     * 在事务内消费数据库游标，保持连接有效。按筛选条件逐行写出 CSV，绝不导出问答正文。
     */
    @Transactional(readOnly = true)
    public void export(AgentFeedbackQueryRequest request, String orgId, OutputStream output) throws IOException {
        boolean includeTitle = PermissionUtils.hasPermission(PermissionConstants.OPERATION_LOG_READ);
        boolean english = Locale.ENGLISH.getLanguage().equals(LocaleContextHolder.getLocale().getLanguage());
        var formatter = request.getTimeZone() == null ? EXPORT_TIME : EXPORT_TIME.withZone(request.getTimeZone());
        var writer = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8));
        try (var rows = mapper.export(request, orgId, includeTitle)) {
            writer.write('\uFEFF');
            writeRow(writer, includeTitle, Translator.get("agent.feedback.time"), Translator.get("agent.feedback.user"),
                    Translator.get("agent.feedback.reasons"), Translator.get("agent.feedback.description"),
                    Translator.get("agent.feedback.model"), Translator.get("agent.feedback.conversation"));
            for (Row row : rows) {
                String labels = AgentFeedbackReason.fromCodes(row.reasonCodes()).stream()
                        .map(reason -> english ? reason.getEnglishLabel() : reason.getLabel())
                        .collect(Collectors.joining(english ? ", " : "、"));
                writeRow(writer, includeTitle, formatter.format(Instant.ofEpochMilli(row.feedbackTime())),
                        row.userName(), labels, row.description(), row.modelName(), row.conversationTitle());
            }
        }
        writer.flush();
    }

    private static void writeRow(BufferedWriter writer, boolean includeTitle, String... values) throws IOException {
        int size = includeTitle ? values.length : values.length - 1;
        for (int i = 0; i < size; i++) {
            if (i > 0) {
                writer.write(',');
            }
            writer.write(csvCell(values[i]));
        }
        writer.write("\r\n");
    }

    /**
     * 引号只能处理 CSV 分隔符。公式前缀另加单引号，避免表格软件执行来自用户的输入。
     */
    static String csvCell(String value) {
        if (value == null) {
            return "\"\"";
        }
        String trimmed = value.stripLeading();
        boolean formula = !trimmed.isEmpty() && "=+-@＝＋－＠".indexOf(trimmed.charAt(0)) >= 0;
        return (formula ? "\"'" : "\"") + value.replace("\"", "\"\"") + "\"";
    }
}
