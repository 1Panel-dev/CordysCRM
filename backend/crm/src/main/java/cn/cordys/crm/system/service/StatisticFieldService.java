package cn.cordys.crm.system.service;

import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.condition.BaseCondition;
import cn.cordys.common.dto.condition.CombineSearch;
import cn.cordys.common.dto.condition.FilterCondition;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.statistic.StatisticAggregateRequest;
import cn.cordys.common.statistic.StatisticConditionConverter;
import cn.cordys.common.statistic.StatisticCursorRequest;
import cn.cordys.common.statistic.StatisticSqlMapper;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.CaseFormatUtils;
import cn.cordys.common.util.JSON;
import cn.cordys.common.utils.ConditionFilterUtils;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.system.constants.FieldType;
import cn.cordys.crm.system.constants.StatisticDataScope;
import cn.cordys.crm.system.constants.StatisticEmptyResultMode;
import cn.cordys.crm.system.constants.StatisticEmptyValueMode;
import cn.cordys.crm.system.constants.StatisticType;
import cn.cordys.crm.system.constants.StatisticUpdateScope;
import cn.cordys.crm.system.domain.ModuleField;
import cn.cordys.crm.system.domain.ModuleForm;
import cn.cordys.crm.system.dto.StatisticFieldSourceDTO;
import cn.cordys.crm.system.dto.field.DatasourceField;
import cn.cordys.crm.system.dto.field.StatisticField;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.mapper.ExtStatisticMapper;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 统计字段刷新服务。
 * <p>
 * 统计字段的值来源于「目标表单中通过数据源单选字段关联到当前记录的 N 条数据」, 与公式字段由前端
 * 计算提交不同, 统计值只能由后端聚合后写回, 因此需要六个触发入口:
 * </p>
 * <ol>
 * <li>保存表单配置时, 先对比新旧统计字段配置, 有变化才异步刷新该表单的存量数据
 * ({@link #refreshOnConfigSave});</li>
 * <li>目标表单<b>新增</b>关联数据时刷新被关联记录 ({@link #refreshByRelatedDataChange}) ——
 * 新数据没有「变更前」的关联关系, 读到当前的关联值刷一条就够了;</li>
 * <li>目标表单<b>变更</b>关联数据时刷新被关联记录, 关联关系变更<b>前后</b>的两条宿主记录都要算
 * ({@link #captureRelatedHosts} / {@link #captureRelatedHostsForFieldChange} +
 * {@link #refreshAfterRelatedChange}, 成对使用, 覆盖单条编辑与批量编辑);</li>
 * <li>目标表单<b>删除</b>关联数据时刷新被关联记录 ({@link #captureRelatedHosts} +
 * {@link #refreshAfterRelatedDelete}, 成对使用, 见其 javadoc);</li>
 * <li>各模块新增资源后, 刷新该条记录上的全部统计字段 ({@link #refreshDataStatisticFields});</li>
 * <li>用户在详情页/编辑页手动刷新某条数据上的某个统计字段 ({@link #refreshField})。</li>
 * </ol>
 * <p>
 * 第 3、4 两个入口的形状一样, 都是「写入前捕获、写入后重算」: 关联值本身就是被写入毁掉的东西,
 * 而重算又必须在写入之后做, 两个时间点无法合并, 只能拿写入前的快照补上「变更前被关联的是谁」。
 * </p>
 * <p>
 * 统计值写回宿主的字段值表({@code
 * <table>
 * _field}), 与普通自定义字段同表同格式,
 * 读取时由 {@code StatisticResolver} 格式化展示。
 * </p>
 * <p>
 * <b>已知边界</b>: 变更与删除两条路径都只能覆盖捕获那一刻还存在的宿主记录, 捕获与重算之间的
 * 时间窗见 {@link #captureRelatedHosts}; 「统计范围」为「符合条件」时右值取不到的条件会被整条丢掉,
 * 口径见 {@link #resolveScopeConditions}。
 * </p>
 */
@Slf4j
@Service
public class StatisticFieldService {

    /**
     * 游标分页每页条数。
     */
    private static final int PAGE_SIZE = 500;

    /**
     * 单个统计字段最多同时处理几页。
     * <p>
     * 并行度不是越高越好: 每页都要做一批聚合查询加写回, 并行度过高会打满数据库连接池。
     * </p>
     */
    private static final int MAX_PARALLEL_PAGE = 4;

    /**
     * 字段值表后缀, 与 {@code LeadField} 等实体的 {@code @Table} 命名保持一致。
     */
    private static final String FIELD_TABLE_SUFFIX = "_field";

    /**
     * 大字段值表后缀。
     */
    private static final String BLOB_TABLE_SUFFIX = "_field_blob";

    /**
     * 业务快照表使用宿主表名加 _snapshot，值列和关联列共用以下前缀。
     */
    private static final Map<String, String> SNAPSHOT_PREFIXES = Map.of(
            "contract", "contract",
            "sales_order", "order",
            "contract_invoice", "invoice");

    /**
     * 主表列名的合法形式, 用于把 {@link BusinessModuleField} 的列名拼进 SQL 之前再卡一道。
     * <p>
     * 不允许大写: 枚举里写的是驼峰, 必须经 {@link CaseFormatUtils#camelToUnderscore} 转成下划线,
     * 带上大写说明有人绕过了那一步, 拼出来的列名数据库里不存在。
     * </p>
     */
    private static final Pattern COLUMN_NAME_PATTERN = Pattern.compile("^[a-z][a-z0-9_]*$");

    /**
     * 统计范围条件的右值取自宿主记录时, {@code value} 里用来记引用字段ID的键名。
     * <p>
     * {@link FilterCondition} 没有地方放「值来自哪个字段」, 而宿主记录的值在保存配置时还不存在,
     * 配置里只能先存一个引用对象, 刷新时再按每条数据把值换进去。详见 {@link #scopeCondition}。
     * </p>
     */
    private static final String REF_FIELD_ID = "refFieldId";

    /**
     * 统计范围条件里记「拿目标表单的哪个字段比」的键名, 设计器筛选弹窗产出的结构。
     * <p>
     * 与 {@link #CONDITION_NAME} 是同一件事的两种存法: 这个键名给的是弹窗结构
     * ({@code {searchMode, conditions[{leftFieldId, ...}]}}), {@code name} 给的是高级搜索结构。
     * 两种配置都可能出现在库里(详见 {@code StatisticConditionConverter#toCondition}), 所以两个都认。
     * </p>
     */
    private static final String CONDITION_LEFT_FIELD_ID = "leftFieldId";

    /**
     * 统计范围条件里记字段ID的另一个键名, 高级搜索结构({@link FilterCondition#getName()})。见
     * {@link #CONDITION_LEFT_FIELD_ID}。
     */
    private static final String CONDITION_NAME = "name";

    /**
     * 标准模块表单的物理表名, 取自各模块主实体的 {@code @Table} 注解。
     * <p>
     * 没有直接复用 {@code FieldSourceType}: 那是「数据源」维度的枚举, 既缺跟进计划/跟进记录,
     * 也不能用 {@code safeValueOf(formKey)} 反查 —— 那个方法认得的是枚举名(大写),
     * 传表单Key进去会一律落到自定义表单上。表里没有的表单Key即视为自定义表单。
     * </p>
     */
    private static final Map<String, String> FORM_KEY_TABLE = Map.ofEntries(
            Map.entry(FormKey.CLUE.getKey(), "clue"),
            Map.entry(FormKey.CUSTOMER.getKey(), "customer"),
            Map.entry(FormKey.CONTACT.getKey(), "customer_contact"),
            Map.entry(FormKey.FOLLOW_RECORD.getKey(), "follow_up_record"),
            Map.entry(FormKey.FOLLOW_PLAN.getKey(), "follow_up_plan"),
            Map.entry(FormKey.OPPORTUNITY.getKey(), "opportunity"),
            Map.entry(FormKey.PRODUCT.getKey(), "product"),
            Map.entry(FormKey.PRICE.getKey(), "product_price"),
            Map.entry(FormKey.QUOTATION.getKey(), "opportunity_quotation"),
            Map.entry(FormKey.CONTRACT.getKey(), "contract"),
            Map.entry(FormKey.INVOICE.getKey(), "contract_invoice"),
            Map.entry(FormKey.CONTRACT_PAYMENT_PLAN.getKey(), "contract_payment_plan"),
            Map.entry(FormKey.CONTRACT_PAYMENT_RECORD.getKey(), "contract_payment_record"),
            Map.entry(FormKey.ORDER.getKey(), "sales_order"));

    /** 自定义表单数据统一落在 custom_form_data，具体表单由请求中的 formKey 再限定。 */
    static String dataTable(String formKey) {
        return FORM_KEY_TABLE.getOrDefault(formKey, "custom_form_data");
    }

    /**
     * 生成快照和后续刷新使用相同的单据范围。
     */
    public static boolean supportsStatisticSnapshot(String formKey) {
        return SNAPSHOT_PREFIXES.containsKey(dataTable(formKey));
    }

    /**
     * 手动刷新统计字段时, 各表单要求的读权限(与 {@code ModuleFieldController} 里各模块的读接口一致)。
     * <p>
     * 刷新接口只收一个字段ID, 参数越少越容易被构造, 所以必须在这里把「有没有资格看这个表单的字段」
     * 补回来, 否则知道字段ID就能拿到别人的数据。
     * </p>
     * <p>
     * 值是列表而不是单个权限: 跟进计划/跟进记录同时挂在线索、客户(记录还包括商机)下,
     * 有其中任意一个读权限即可, 与 {@code FollowUpPlanController} 的 {@code Logical.OR} 一致。
     * </p>
     */
    private static final Map<String, List<String>> FORM_KEY_PERMISSIONS = Map.ofEntries(
            Map.entry(FormKey.CLUE.getKey(), List.of(PermissionConstants.LEAD_MANAGEMENT_READ)),
            Map.entry(FormKey.CUSTOMER.getKey(), List.of(PermissionConstants.CUSTOMER_MANAGEMENT_READ)),
            Map.entry(FormKey.CONTACT.getKey(), List.of(PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_READ)),
            Map.entry(FormKey.FOLLOW_RECORD.getKey(), List.of(PermissionConstants.LEAD_MANAGEMENT_READ,
                    PermissionConstants.CUSTOMER_MANAGEMENT_READ, PermissionConstants.OPPORTUNITY_MANAGEMENT_READ)),
            Map.entry(FormKey.FOLLOW_PLAN.getKey(), List.of(PermissionConstants.LEAD_MANAGEMENT_READ,
                    PermissionConstants.CUSTOMER_MANAGEMENT_READ)),
            Map.entry(FormKey.OPPORTUNITY.getKey(), List.of(PermissionConstants.OPPORTUNITY_MANAGEMENT_READ)),
            Map.entry(FormKey.PRODUCT.getKey(), List.of(PermissionConstants.PRODUCT_MANAGEMENT_READ)),
            Map.entry(FormKey.PRICE.getKey(), List.of(PermissionConstants.PRICE_READ)),
            Map.entry(FormKey.QUOTATION.getKey(), List.of(PermissionConstants.OPPORTUNITY_MANAGEMENT_READ)),
            Map.entry(FormKey.CONTRACT.getKey(), List.of(PermissionConstants.CONTRACT_READ)),
            Map.entry(FormKey.INVOICE.getKey(), List.of(PermissionConstants.CONTRACT_INVOICE_READ)),
            Map.entry(FormKey.CONTRACT_PAYMENT_PLAN.getKey(), List.of(PermissionConstants.CONTRACT_PAYMENT_PLAN_READ)),
            Map.entry(FormKey.CONTRACT_PAYMENT_RECORD.getKey(),
                    List.of(PermissionConstants.CONTRACT_PAYMENT_RECORD_READ)),
            Map.entry(FormKey.ORDER.getKey(), List.of(PermissionConstants.ORDER_READ)));

    @Resource
    private ExtStatisticMapper extStatisticMapper;

    @Resource
    private StatisticSqlMapperRegistry statisticSqlMapperRegistry;

    @Resource
    private ModuleFormCacheService moduleFormCacheService;

    @Resource
    private ResourcePermissionService resourcePermissionService;

    @Resource
    private BaseMapper<ModuleForm> moduleFormMapper;

    @Resource
    private BaseMapper<ModuleField> moduleFieldMapper;

    @Resource(name = "statisticRefreshExecutor")
    private Executor statisticRefreshExecutor;

    /**
     * 自注入代理: 刷新任务跑在线程池里, 需要走代理才能让 {@link #writeStatisticValue} 上的
     * {@code @Transactional} 生效(直接 this 调用不走代理)。
     */
    @Lazy
    @Resource
    private StatisticFieldService self;

    /**
     * 保存表单配置后, 刷新该表单存量数据上的统计字段 (异步)。
     * <p>
     * 由 {@code ModuleFormService} 在配置保存事务的 afterCommit 回调中触发,
     * 保证这里读到的是已经提交的新配置。
     * </p>
     *
     * @param formKey       表单Key
     * @param originFields  保存前的字段配置 (必须在删除旧字段之前取)
     * @param currentFields 保存后的字段配置
     * @param orgId         组织ID
     */
    @Async("threadPoolTaskExecutor")
    public void refreshOnConfigSave(String formKey, List<BaseField> originFields, List<BaseField> currentFields,
            String orgId) {
        try {
            String hostDataTable = dataTable(formKey);

            // 2) 按字段ID给新旧配置建索引。字段ID以 sys_module_field.id 为准,
            //    设计器里改标题不会换ID, 换ID等价于「删一个 + 加一个」。
            Map<String, StatisticField> originMap = indexStatisticFields(originFields);
            Map<String, StatisticField> currentMap = indexStatisticFields(currentFields);

            // 3) 待刷新集合: 新增的字段, 以及配置指纹发生变化的字段。
            List<StatisticField> toRefresh = new ArrayList<>(currentMap.size());
            currentMap.forEach((fieldId, current) -> {
                StatisticField origin = originMap.get(fieldId);
                if (origin == null || !Strings.CS.equals(configFingerprint(origin), configFingerprint(current))) {
                    toRefresh.add(current);
                }
            });

            // 4) 待清理集合: 本次配置里被删掉的统计字段。
            //    残留的旧值不清掉, 详情页会继续显示一个已经不存在的字段的值。
            Set<String> toPurge = new HashSet<>(originMap.keySet());
            toPurge.removeAll(currentMap.keySet());

            // 5) 两个集合都为空说明配置没动, 直接返回 —— 这是绝大多数保存的路径。
            if (toRefresh.isEmpty() && toPurge.isEmpty()) {
                return;
            }

            String hostFieldTable = hostDataTable + FIELD_TABLE_SUFFIX;

            // 6) 异步线程拿不到请求上下文, 但下游的表单配置读取依赖组织上下文, 这里显式设置并在 finally 恢复,
            //    否则线程池复用时会串组织。
            String originOrgId = OrganizationContext.getOrganizationId();
            OrganizationContext.setOrganizationId(orgId);
            try {
                // 7) 先清理被删字段的残留值, 再刷新, 避免被删字段刚清完又被写回。
                for (String fieldId : toPurge) {
                    try {
                        int purged = extStatisticMapper.deleteFieldValuesByFieldId(hostFieldTable, fieldId);
                        log.info("统计字段已删除, 清理历史值: formKey={}, fieldId={}, purged={}", formKey, fieldId, purged);
                    } catch (Exception e) {
                        log.error("统计字段历史值清理失败: formKey={}, fieldId={}", formKey, fieldId, e);
                    }
                }

                // 8) 逐个字段刷新。单个字段失败只记日志, 不影响其它字段。
                for (StatisticField field : toRefresh) {
                    try {
                        refreshFieldData(field, formKey, hostDataTable, orgId);
                    } catch (Exception e) {
                        log.error("统计字段刷新失败: formKey={}, fieldId={}", formKey, field.getId(), e);
                    }
                }
            } finally {
                OrganizationContext.setOrganizationId(originOrgId);
            }
        } catch (Exception e) {
            // @Async 方法的兜底: 刷新失败不能影响配置保存本身
            log.error("统计字段刷新异常: formKey={}, orgId={}", formKey, orgId, e);
        }
    }

    /**
     * 刷新单个统计字段在该表单存量数据上的全部取值 (保存配置时用)。
     * <p>
     * 按页并行: 分页游标必须串行推进(下一页的起点依赖上一页的最后一条), 但「读一页ID」很便宜,
     * 「逐条聚合 + 写回」才是耗时大头, 所以游标在调用线程里顺序推进, 每读出一页就交给线程池,
     * 并保持最多 {@link #MAX_PARALLEL_PAGE} 页在跑。
     * </p>
     * <p>
     * 只用来算存量: 用户手动刷新走的是 {@link #refreshField}, 一次只算一条, 不从这里过,
     * 所以这里不再需要「手动刷新不受更新范围限制」那个开关。
     * </p>
     */
    private void refreshFieldData(StatisticField field, String hostFormKey, String hostDataTable, String orgId) {
        String fieldId = field.getId();

        // 1) 更新范围决定要刷新哪些数据。NONE 表示「现有数据不计算」, 保存配置时跳过:
        //    用户新增字段时通常先选这个, 避免一次性全表重算, 该字段的新数据会在
        //    关联数据变更 / 新建记录时被算出来。
        StatisticUpdateScope updateScope = enumValue(StatisticUpdateScope.class, field.getUpdateScope());
        if (updateScope == StatisticUpdateScope.NONE) {
            log.info("统计字段更新范围为「不计算」, 跳过存量刷新: formKey={}, fieldId={}", hostFormKey, fieldId);
            return;
        }

        // 2) 更新范围条件描述的是宿主表单自己的数据, 与列表页高级搜索是同一个口径:
        //    先由 parseHostCondition 把配置里的弹窗结构转过来, 再复用列表页同一套条件解析,
        //    保证「刷新时算的行」与「列表页看到的行」对得上。
        //    非「符合条件」时给一个空的 CombineSearch 而不是 null: 条件片段里有 `${conditions}.size() > 0`
        //    这样的判断, 传 null 会让 OGNL 直接抛, 而不是短路成「不过滤」。
        CombineSearch hostCondition = new CombineSearch();
        if (updateScope == StatisticUpdateScope.CONDITION) {
            hostCondition = parseHostCondition(field.getUpdateScopeCondition(), hostFormKey);
        }

        // 2.1) 宿主侧的取数语句由宿主表单自己的 Mapper 提供: 条件里的名字是宿主表单上的字段,
        //      哪个名字对应哪个列、要不要 join 部门表, 只有那张表单的 Mapper 知道。
        StatisticSqlMapper hostMapper = statisticSqlMapperRegistry.get(hostFormKey);

        // 3) 目标表单的聚合上下文只构建一次: 里面的解析都与具体数据无关,
        //    放到每条数据里做会白白放大几倍开销。
        //    构建不出来时 buildContext 直接抛, 由调用方的按字段 try/catch 兜住 —— 比返回 null 让这里
        //    静默 return 好: 用户手动刷新时能看到原因, 而不是「点了没反应」。
        StatisticRefreshContext context = buildContext(field, hostDataTable);

        long start = System.currentTimeMillis();
        int total = 0;
        int failed = 0;

        // 4) 游标分页 + 有界并行。
        Deque<Future<RefreshResult>> inFlight = new ArrayDeque<>(MAX_PARALLEL_PAGE);
        String lastId = null;
        while (true) {
            // 每页一份请求对象: 游标位置是这一页独有的, 逐页新建比复用同一个实例再改字段更难写错
            StatisticCursorRequest cursorRequest = new StatisticCursorRequest();
            cursorRequest.setOrgId(orgId);
            cursorRequest.setFormKey(hostFormKey);
            cursorRequest.setLastId(lastId);
            cursorRequest.setLimit(PAGE_SIZE);
            cursorRequest.setScopeCondition(hostCondition);
            List<String> dataIds = hostMapper.selectStatisticHostDataIds(cursorRequest);
            if (CollectionUtils.isEmpty(dataIds)) {
                break;
            }
            lastId = dataIds.getLast();

            inFlight.addLast(CompletableFuture.supplyAsync(
                    () -> refreshPage(context, hostFormKey, dataIds, orgId), statisticRefreshExecutor));

            // 维持并行窗口: 最早的先收获, 保证同时在跑的数据行数是有界的
            if (inFlight.size() >= MAX_PARALLEL_PAGE) {
                RefreshResult result = await(inFlight.removeFirst());
                total += result.success();
                failed += result.failed();
            }

            if (dataIds.size() < PAGE_SIZE) {
                break;
            }
        }
        while (!inFlight.isEmpty()) {
            RefreshResult result = await(inFlight.removeFirst());
            total += result.success();
            failed += result.failed();
        }

        // 5) 汇总日志: 刷新条数/失败条数, 便于排查「改了配置但值没变」这类问题
        log.info("统计字段刷新完成: formKey={}, fieldId={}, refreshed={}, failed={}, cost={}ms",
                hostFormKey, fieldId, total, failed, System.currentTimeMillis() - start);
    }

    /**
     * 刷新一页数据: 逐条重算并写回。
     * <p>
     * 统计字段是派生数据, 单条算不出来不应该影响这一页的其它数据, 所以逐条 try/catch;
     * 写回走 {@link #writeStatisticValue}, 每条一个事务, 失败的那条不会把整页拖回滚。
     * </p>
     */
    private RefreshResult refreshPage(StatisticRefreshContext context, String formKey, List<String> dataIds,
            String orgId) {
        // 线程池线程没有请求上下文, 每条任务自己设置并恢复组织, 避免线程复用时串组织
        String originOrgId = OrganizationContext.getOrganizationId();
        OrganizationContext.setOrganizationId(orgId);
        List<String> refreshed = new ArrayList<>();
        int failed = 0;
        try {
            for (String dataId : dataIds) {
                try {
                    refreshOneRecord(context, dataId, orgId);
                    refreshed.add(dataId);
                } catch (Exception e) {
                    failed++;
                    log.error("统计字段单条刷新失败: fieldId={}, dataId={}", context.field.getId(), dataId, e);
                }
            }
            refreshDependents(formKey, context.field.getId(), refreshed, orgId, Set.of());
            return new RefreshResult(refreshed.size(), failed);
        } finally {
            OrganizationContext.setOrganizationId(originOrgId);
        }
    }

    /**
     * 对单条宿主数据重算并写回。
     * <p>
     * 五个入口里「算一条」的动作都是它, 口径只此一份 —— 分别实现迟早会出现
     * 「同一个字段在不同入口下算出不同的值」。
     * </p>
     * <p>
     * 组织上下文与异常处理由调用方负责: 批量刷新要按条容错, 单条入口要抛出去让用户看到失败。
     * </p>
     *
     * @return 实际落库的值, 返回 null 表示按空值处理(值行被清掉, 前端显示「-」)
     */
    private BigDecimal refreshOneRecord(StatisticRefreshContext context, String dataId, String orgId) {
        // 1) 统计范围条件按当前这条数据现算: 其中「右值取自宿主记录」的那类条件, 每条数据的值都不一样。
        //    每条数据一份请求对象, 不能改上下文里那份模板 —— 一页数据是并行刷的, 几个线程共用同一个上下文,
        //    改共享对象会串值。
        StatisticAggregateRequest request = new StatisticAggregateRequest();
        request.setOrgId(orgId);
        request.setTargetFormKey(context.targetFormKey);
        request.setDataId(dataId);
        request.setRelatedFieldId(context.relatedFieldId);
        request.setRelatedBusinessKey(context.relatedBusinessKey);
        request.setStatisticFieldId(context.statisticFieldId);
        request.setStatisticBusinessKey(context.statisticBusinessKey);
        request.setStatisticType(context.statisticType);
        request.setAvgSkipEmpty(context.avgSkipEmpty);
        request.setScopeCondition(resolveScopeConditions(context, dataId));

        // 2) 聚合语句由目标表单自己的 Mapper 提供: 统计范围条件里的名字是目标表单上的字段,
        //    同一个名字(如 products)在线索上是 JSON 数组列、在价格上是子表, 一套通用渲染必然猜错。
        BigDecimal value = readWithRetry(() -> statisticSqlMapperRegistry.get(context.targetFormKey)
                .selectStatisticAggregate(request), context.field.getId());
        // 3) 走代理调用, 让 writeStatisticValue 上的 @Transactional 生效(直接 this 调用不走代理)
        return self.writeStatisticValue(context, dataId, value);
    }

    /**
     * 只重试一次临时资源故障导致的只读查询。写入、死锁和配置错误仍交由原事务和调用方处理。
     */
    private <T> T readWithRetry(Supplier<T> query, String key) {
        try {
            return query.get();
        } catch (TransientDataAccessResourceException e) {
            log.warn("统计字段查询临时失败，重试一次: orgId={}, key={}", OrganizationContext.getOrganizationId(), key, e);
            return query.get();
        }
    }

    /**
     * 在同一事务内写入宿主字段值表和已有的单据快照，清空统计值时也同步清理快照。
     * <p>
     * 先删后插而不是 update: 字段值表没有 (resource_id, field_id) 唯一索引,
     * 直接 update 在历史脏数据下会更新不全, 先清再插天然幂等。
     * </p>
     *
     * @param context 刷新上下文
     * @param dataId  宿主数据ID
     * @param value   聚合结果, null 表示没有命中数据
     * @return 实际落库的值, 返回 null 表示按空值处理。返回值给手动刷新接口用:
     *         用户点一次刷新, 前端要立刻显示新值, 否则只能再查一遍详情, 白跑一趟。
     */
    @Transactional(rollbackFor = Exception.class)
    public BigDecimal writeStatisticValue(StatisticRefreshContext context, String dataId, BigDecimal value) {
        String hostFieldTable = context.hostDataTable + FIELD_TABLE_SUFFIX;
        // 空结果的判定分两种:
        // - SUM/AVG 没有任何命中数据时 SQL 返回 null(不是 0), 所以 value == null 就是空结果;
        //   注意不能把 0 也当成空结果 —— 一批金额恰好对冲为 0 的记录, 展示成「-」是错的。
        // - COUNT 没有命中数据时返回的是 0, 这里 0 就是空结果。
        boolean emptyResult = value == null || (isCount(context) && value.signum() == 0);
        if (emptyResult) {
            value = StatisticEmptyResultMode.ZERO.name().equalsIgnoreCase(context.emptyResultMode)
                    ? BigDecimal.ZERO : null;
        }
        String fieldId = context.field.getId();
        String fieldValue = value == null ? null : value.stripTrailingZeros().toPlainString();
        extStatisticMapper.deleteFieldValue(hostFieldTable, fieldId, dataId);
        if (fieldValue != null) {
            extStatisticMapper.insertFieldValue(hostFieldTable, IDGenerator.nextStr(), dataId, fieldId, fieldValue);
        }
        if (!context.newRecord) {
            syncSnapshotValue(context.hostDataTable, dataId, fieldId, fieldValue);
        }
        return value;
    }

    /**
     * 在字段写入事务中锁定当前业务快照，只改对应的统计字段，保留历史版本中的其他属性。
     */
    private void syncSnapshotValue(String dataTable, String dataId, String fieldId, String fieldValue) {
        String prefix = SNAPSHOT_PREFIXES.get(dataTable);
        if (prefix == null) {
            return;
        }
        String value = extStatisticMapper.selectSnapshotValueForUpdate(dataTable, prefix, dataId);
        if (StringUtils.isBlank(value)) {
            return;
        }
        ObjectNode snapshot = JSON.parseObject(value, ObjectNode.class);
        ArrayNode fields = snapshot.withArray("moduleFields");
        boolean found = false;
        boolean changed = false;
        for (int i = fields.size() - 1; i >= 0; i--) {
            if (!(fields.get(i) instanceof ObjectNode field) || !fieldId.equals(field.path("fieldId").asString())) {
                continue;
            }
            if (fieldValue == null || found) {
                fields.remove(i);
                changed = true;
            } else if (!fieldValue.equals(field.path("fieldValue").asString())) {
                field.put("fieldValue", fieldValue);
                changed = true;
            }
            found = true;
        }
        if (!found && fieldValue != null) {
            fields.addObject().put("fieldId", fieldId).put("fieldValue", fieldValue);
            changed = true;
        }
        if (changed) {
            extStatisticMapper.updateSnapshotValue(dataTable, prefix, dataId, JSON.toJSONString(snapshot));
        }
    }

    /**
     * 是否是计数统计。
     */
    private boolean isCount(StatisticRefreshContext context) {
        return StatisticType.COUNT.name().equalsIgnoreCase(context.statisticType);
    }

    /**
     * 目标表单的关联数据<b>新增</b>后, 自动刷新被关联记录的统计字段。
     * <p>
     * <b>只用于新增</b>: 这条路径拿不到、也不需要「变更前」的关联值 —— 记录是刚建的, 之前谁都没关联过。
     * 数据被<b>编辑</b>(含批量编辑)时改走 {@link #captureRelatedHosts} +
     * {@link #refreshAfterRelatedChange}: 关联字段从 A 改成 B 时, 只按写入后的值刷新会漏掉 A,
     * A 上那条统计值会一直停在旧值上。
     * </p>
     *
     * @param targetFormKey 发生变更的数据所属表单Key
     * @param targetDataId  发生变更的数据ID
     * @param orgId         组织ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void refreshByRelatedDataChange(String targetFormKey, String targetDataId, String orgId) {
        refreshHosts(captureRelatedHosts(targetFormKey, List.of(targetDataId), orgId));
    }

    /**
     * 捕获「删掉这些数据会影响到哪些宿主记录」, <b>必须在删除之前调用</b>。
     * <p>
     * <b>为什么要分成两步</b>: 关联值本身就是被删掉的东西 —— 关联字段是业务字段时它落在主表列上,
     * 随主行一起没了; 是自定义字段时它落在 {@code
     * <table>
     * _field} 里, 被各模块的
     * {@code xxxFieldService.deleteByResourceIds} 清掉。所以「这条数据关联了谁」删完就再也查不到。
     * 而重算又必须发生在删除<b>之后</b>, 否则被删的那条还会被算进去。两个时间点无法合并,
     * 只能在删除前把宿主ID捕出来、删除后拿这份快照去重算。
     * </p>
     * <p>
     * 单条编辑与删除走这里; 批量编辑走 {@link #captureRelatedHostsForFieldChange}
     * (多一个字段过滤, 见其 javadoc), 两者共用一个方法体。
     * </p>
     * <p>
     * <b>调用方式</b>是两条语句夹住写入本身:
     * </p>
     *
     * <pre>
     * StatisticHostScope scope = service.captureRelatedHosts(formKey, reallyWrittenIds, orgId);
     * // ...原有删除/更新语句...
     * service.refreshAfterRelatedDelete(scope); // 删除
     * service.refreshAfterRelatedChange(scope, ids); // 编辑
     * </pre>
     * <p>
     * <b>已知边界</b>: 只捕得到调用这一刻还存在的关联关系。捕获与重算之间的时间窗里,
     * 若有人改动了这些目标数据的关联字段, 重算用的是改动前的关系(改动本身会触发变更入口
     * 覆盖掉新宿主, 两边的差异最终会收敛)。
     * </p>
     * <p>
     * <b>为什么整个方法体都是 fail-safe 的</b>: 捕获阶段排在调用方的写入<b>之前</b>,
     * 它抛出去就等于把这次编辑/删除整条带下去 —— 而它做的只是派生数据的准备工作。
     * 所以反查、读表单配置、解析字段全部包在 try 里, 出任何问题都退化成「本次不重算」:
     * 统计值偏大还能靠详情页的刷新按钮或重存一次表单配置补回来, 写入失败没有补的机会。
     * </p>
     *
     * @param targetFormKey 被删数据所属表单Key
     * @param targetDataIds 实际会被删掉的数据ID(不是请求里的ID —— 批量删往往先按阶段/权限过滤掉一部分)
     * @param orgId         组织ID
     * @return 重算范围, 交给 {@link #refreshAfterRelatedDelete}; 没有统计字段引用这个表单时是空的
     */
    public StatisticHostScope captureRelatedHosts(String targetFormKey, Collection<String> targetDataIds,
            String orgId) {
        return capture(targetFormKey, null, targetDataIds, orgId);
    }

    /**
     * 捕获「这批数据被改之前, 它们关联着哪些宿主记录」, <b>必须在写入之前调用</b>。
     * <p>
     * 与 {@link #captureRelatedHosts} 只差一个 {@code changedFieldId}: 批量编辑一次只改一个字段,
     * 改的如果与统计值无关(既不是关联字段, 也不是被统计字段、统计范围里用到的字段, 见
     * {@link #affectsStatisticValue}), 统计值<b>不可能</b>变化, 变更前后的宿主是同一批 ——
     * 那就没必要按行数把关联值逐条读出来。这个判断放在这里而不是让调用方自己判, 是为了让「改的是哪个字段」
     * 只可能有一个来源: 捕获时用它过滤, 重算时从 scope 里读同一个值再过滤一遍。
     * </p>
     * <p>
     * <b>为什么这个短路非有不可</b>: 不短路的话, 每一次批量编辑(哪怕改的只是备注)都要为选中的每一行
     * 做一遍关联值点查, 而且变更路径要做两轮(变更前、变更后各一轮)。短路之后, 最常见的
     * 「改一个跟统计无关的字段」退化成一次反查, 与「这张表单根本没有统计字段」一样便宜。
     * </p>
     * <p>
     * 批量编辑按关联字段批量查出宿主，避免逐行往返数据库。
     * </p>
     *
     * @param targetFormKey  被改数据所属表单Key
     * @param changedFieldId 本次批量编辑改的那个字段ID; 为空时退化成不做字段过滤(与删除同口径)
     * @param targetDataIds  实际会被改动的数据ID(合同/订单等先按权限过滤, 要用过滤后的那份)
     * @param orgId          组织ID
     * @return 重算范围, 交给 {@link #refreshAfterRelatedChange}
     */
    public StatisticHostScope captureRelatedHostsForFieldChange(String targetFormKey, String changedFieldId,
            Collection<String> targetDataIds, String orgId) {
        return capture(targetFormKey, changedFieldId, targetDataIds, orgId);
    }

    /**
     * 捕获的公共实现, 两个入口只差是否需要按字段过滤。
     *
     * @param changedFieldId 为空表示不按字段过滤(删除、单条编辑)
     */
    private StatisticHostScope capture(String targetFormKey, String changedFieldId,
            Collection<String> targetDataIds, String orgId) {
        String originOrgId = OrganizationContext.getOrganizationId();
        OrganizationContext.setOrganizationId(orgId);
        try {
            // 1) 反查: 统计目标就是 targetFormKey 的统计字段。一个都没有就直接返回 ——
            //    绝大多数表单不是统计目标, 这条路径必须足够便宜, 否则会拖慢每一次写入。
            List<StatisticFieldRef> refs = findStatisticFieldsByTargetForm(targetFormKey, orgId);
            if (refs.isEmpty() || CollectionUtils.isEmpty(targetDataIds)) {
                return new StatisticHostScope(targetFormKey, orgId, changedFieldId, Collections.emptyList());
            }

            // 2) 批量编辑的字段过滤: 改的字段与这个统计字段的值无关时, 统计值不可能变。
            //    有关的一共三类字段(见 affectsStatisticValue) —— 关联字段、被统计字段、统计范围条件里用到的字段。
            //    对这里的判断来说三者一视同仁: 它们的ID都来自目标表单的表单配置, 与请求里的 fieldId 同一个ID空间。
            if (StringUtils.isNotBlank(changedFieldId)) {
                refs = refs.stream()
                        .filter(ref -> affectsStatisticValue(ref.field(), changedFieldId))
                        .toList();
                if (refs.isEmpty()) {
                    return new StatisticHostScope(targetFormKey, orgId, changedFieldId, Collections.emptyList());
                }
            }

            String targetDataTable = dataTable(targetFormKey);

            Map<String, BaseField> targetFields;
            try {
                targetFields = toFieldMap(moduleFormCacheService.getConfig(targetFormKey, orgId));
            } catch (Exception e) {
                log.warn("读取统计目标表单配置失败，改查关联字段: orgId={}, targetFormKey={}", orgId, targetFormKey, e);
                targetFields = Collections.emptyMap();
            }

            // 多个统计字段可能共用同一个关联字段，每次捕获只读一次，写入后重新捕获。
            Map<String, List<String>> relatedIds = new HashMap<>();
            Set<HostRecord> hosts = new LinkedHashSet<>();
            for (StatisticFieldRef ref : refs) {
                String relatedId = ref.field().getRelatedFieldId();
                try {
                    List<String> ids = relatedIds.get(relatedId);
                    if (ids == null) {
                        BaseField relation = targetFields.get(relatedId);
                        if (relation == null) {
                            relation = loadRelatedField(targetFormKey, orgId, relatedId);
                        }
                        ids = readRelatedIds(targetFormKey, targetDataTable, orgId, targetDataIds, relatedId, relation);
                        relatedIds.put(relatedId, ids);
                    }
                    for (String id : ids) {
                        if (StringUtils.isNotBlank(id)) {
                            hosts.add(new HostRecord(ref.hostFormKey(), ref.hostDataTable(), ref.field(), id));
                        }
                    }
                } catch (Exception e) {
                    log.error("捕获统计关联失败: orgId={}, targetFormKey={}, relatedFieldId={}, fieldId={}",
                            orgId, targetFormKey, relatedId, ref.field().getId(), e);
                }
            }
            return new StatisticHostScope(targetFormKey, orgId, changedFieldId, List.copyOf(hosts));
        } catch (Exception e) {
            // 单次反查失败不阻断业务写入，变更前后的另一次捕获仍可参与重算。
            log.error("捕获统计字段宿主失败: orgId={}, targetFormKey={}, changedFieldId={}",
                    orgId, targetFormKey, changedFieldId, e);
            return new StatisticHostScope(targetFormKey, orgId, changedFieldId, Collections.emptyList());
        } finally {
            OrganizationContext.setOrganizationId(originOrgId);
        }
    }

    /**
     * 改目标表单上的 {@code changedFieldId}, 会不会改变这个统计字段算出来的值。
     * <p>
     * 统计值由「哪些数据算在内」与「算进去的每条各是多少」两部分决定, 对应到配置上是三类字段:
     * </p>
     * <ul>
     * <li><b>关联字段</b>({@code relatedFieldId}): 改它等于把这条数据从一条宿主挪到另一条宿主,
     * 新旧两边都要重算;</li>
     * <li><b>被统计字段</b>({@code statisticFieldId}): 关联关系没动, 但聚合进去的那个数变了 ——
     * 宿主照旧要重算。COUNT 没有这个字段, 比较恒不成立;</li>
     * <li><b>统计范围条件里用到的字段</b>({@code combineSearch}): 条件比的就是目标表单上的列,
     * 列值一改, 这条数据还算不算在内也跟着变。</li>
     * </ul>
     * <p>
     * 不属于这三类时返回 false。这是批量编辑的绝大多数场景(改备注、改标签), 一次都不该多查。
     * </p>
     *
     * @param field          统计字段配置(来自宿主表单)
     * @param changedFieldId 本次批量编辑改的字段ID
     */
    private static boolean affectsStatisticValue(StatisticField field, String changedFieldId) {
        if (Strings.CS.equals(changedFieldId, field.getRelatedFieldId())) {
            return true;
        }
        if (Strings.CS.equals(changedFieldId, field.getStatisticFieldId())) {
            return true;
        }
        return conditionFieldIds(field.getCombineSearch()).contains(changedFieldId);
    }

    /**
     * 统计范围的条件里出现过的目标表单字段ID。
     * <p>
     * 不按结构解析这份配置, 只按 key 递归地捞: 设计器筛选弹窗产出的结构里叫 {@code leftFieldId},
     * 历史上按高级搜索结构存过的老配置里叫 {@code name}, 两种都收。多收只会让本该重算的宿主多算一次
     * (重算是先删后插的, 同样的结果再算一遍还是一样), 漏收才会让统计值停在旧值上 ——
     * 所以这里刻意宽松, 顺带也就不必跟着条件结构的演进去改。
     * </p>
     */
    private static Set<String> conditionFieldIds(Map<String, Object> combineSearch) {
        Set<String> fieldIds = new HashSet<>();
        collectConditionFieldIds(combineSearch, fieldIds);
        return fieldIds;
    }

    private static void collectConditionFieldIds(Object node, Set<String> fieldIds) {
        if (node instanceof Map<?, ?> map) {
            collectConditionFieldId(map.get(CONDITION_LEFT_FIELD_ID), fieldIds);
            collectConditionFieldId(map.get(CONDITION_NAME), fieldIds);
            map.values().forEach(value -> collectConditionFieldIds(value, fieldIds));
        } else if (node instanceof Collection<?> values) {
            values.forEach(value -> collectConditionFieldIds(value, fieldIds));
        }
    }

    private static void collectConditionFieldId(Object value, Set<String> fieldIds) {
        if (value instanceof String fieldId && StringUtils.isNotBlank(fieldId)) {
            fieldIds.add(fieldId);
        }
    }

    /**
     * 重算 {@link #captureRelatedHosts} 捕获到的宿主记录, <b>必须在删除之后调用</b>。
     * <p>
     * 与 {@link #refreshAfterRelatedChange} 的差别只在重算范围怎么来: 删除之后那些记录已经不存在了,
     * 用写入前的快照就够了; 编辑之后关联关系可能换了人, 所以还要再捕一次取并集。
     * 拿到范围之后算与写的动作完全一样, 都落在 {@link #refreshHosts} 上。
     * </p>
     * <p>
     * <b>为什么刷新前要判宿主还在不在</b>: 删除会级联, 宿主记录本身很可能正躺在同一次删除里。
     * 以 {@code CustomerService#deleteCustomerResource} 为例 —— 它先删客户主行与 {@code customer_field},
     * 再级联删跟进记录, 而跟进记录的关联字段有可能正好指回这个客户。这时候重算会给一条已经不存在的
     * 记录调 {@link #writeStatisticValue}, 而它是无存在性判断的「先删后插」, 于是留下一行孤儿值;
     * 更糟的是清 {@code customer_field} 的那一步已经跑过去了, 孤儿行不会再被清掉。
     * 现有各 delete 方法的语句顺序恰好是安全的(先删主行再级联), 但那是巧合,
     * 把这条判断放在这里, 安全性就由代码本身保证。
     * </p>
     *
     * @param scope {@link #captureRelatedHosts} 的返回值; 传 null 或空范围时什么都不做
     */
    @Transactional(rollbackFor = Exception.class)
    public void refreshAfterRelatedDelete(StatisticHostScope scope) {
        refreshHosts(scope);
    }

    /**
     * 重算「关联关系被改动」影响到的宿主记录, <b>必须在写入之后调用</b>。
     * <p>
     * <b>与删除路径的差别</b>: 删除只需要重算写入前捕到的那一批; 而把关联字段从 A 改成 B 之后,
     * A 那边少了一条、B 那边多了一条, <b>两条宿主记录都变了</b>, 只按写入后的值刷新会把 A 永久漏掉。
     * 所以这里在写入后再捕一次, 与写入前那份取<b>并集</b>一起重算。
     * </p>
     * <p>
     * <b>调用方式</b>是两条语句夹住写入本身:
     * </p>
     *
     * <pre>
     * StatisticHostScope scope = service.captureRelatedHosts(formKey, ids, orgId);
     * // ...原有 UPDATE 语句...
     * service.refreshAfterRelatedChange(scope, ids);
     * </pre>
     * <p>
     * 顺带兜住了两个原本会漏掉的场景: 关联字段被<b>清空</b>时, 写入后读不到宿主
     * (新增入口遇到空值直接跳过), 只有写入前捕到的那份能把它算回 0; 关联关系压根没动时,
     * 并集里的两份是同一批 record, 去重后与只刷一次等价。批量编辑走
     * {@link #captureRelatedHostsForFieldChange} 时, 两次捕获都带同一个字段过滤条件 ——
     * 改的字段与统计值无关时两边都直接返回空范围, 整体塌缩成一次反查。
     * </p>
     * <p>
     * <b>写入后那次捕获失败不用在这里兜</b>: {@link #captureRelatedHosts} 整段是 fail-safe 的,
     * 失败时给回一个空范围, 并集里只剩写入前那份, 退化成「旧宿主照刷, 新宿主这次漏掉」——
     * 再包一层 try/catch 只会把这条口径写在两个地方。
     * </p>
     *
     * @param scope         {@link #captureRelatedHosts} /
     *                      {@link #captureRelatedHostsForFieldChange} 的返回值; 传 null 时什么都不做
     * @param targetDataIds 与捕获时同一份数据ID(实际被写入的那些, 不是请求里的全部)
     */
    @Transactional(rollbackFor = Exception.class)
    public void refreshAfterRelatedChange(StatisticHostScope scope, Collection<String> targetDataIds) {
        if (scope == null) {
            return;
        }
        // 捕获用的是 scope 里的 targetFormKey / orgId / changedFieldId, 不再从入参传一遍:
        // 两个阶段必须同一份口径, 少一个入参就少一次传错的机会。
        StatisticHostScope current = capture(scope.targetFormKey(), scope.changedFieldId(), targetDataIds,
                scope.orgId());
        // 并集重新包一个同口径的 scope: 重算阶段只认「一批宿主记录」, 不关心它们来自哪一次捕获。
        refreshHosts(new StatisticHostScope(scope.targetFormKey(), scope.orgId(), scope.changedFieldId(),
                unionHosts(current, scope)));
    }

    /**
     * 写入前、写入后两份捕获的并集, <b>新捕到的排在前面</b>。
     * <p>
     * HostRecord 是 record, 两条记录值相等即同一个宿主, 所以「关联关系没变」时并集收敛成一条,
     * 不会把同一条宿主记录重算两遍。
     * </p>
     * <p>
     * 顺序不是随意的: {@link #refreshHosts} 按统计字段分组后拿 {@code group.getFirst()} 去建刷新上下文,
     * 把新捕获的放前面, 万一两次捕获之间这张表单的配置刚被保存过, 用的也是新的那份字段定义。
     * </p>
     */
    private static List<HostRecord> unionHosts(StatisticHostScope current, StatisticHostScope previous) {
        Set<HostRecord> hosts = new LinkedHashSet<>(current.hosts());
        hosts.addAll(previous.hosts());
        return List.copyOf(hosts);
    }

    /**
     * 重算一批宿主记录, 变更与删除两个入口共用这一份。
     * <p>
     * 拿到宿主ID之后算与写的动作完全一样, 差别只在宿主ID是「写入前捕的快照」还是
     * 「写入后重读的当前值 + 快照」—— 那是调用方的事, 到这里已经合并成一张表了。
     * </p>
     *
     * @param scope 重算范围; 传 null 或空范围时什么都不做
     */
    private void refreshHosts(StatisticHostScope scope) {
        refreshHosts(scope, Set.of());
    }

    /**
     * 统计字段也能作为另一表单的聚合值或筛选条件。先完成当前字段的整批写入，再按关联重算下一层。
     * 只沿当前依赖路径防环，避免不同分支汇入同一字段时漏掉后写入的值。
     */
    private void refreshDependents(String formKey, String fieldId, List<String> ids, String orgId,
            Set<String> path) {
        if (ids.isEmpty()) {
            return;
        }
        StatisticHostScope dependents = captureRelatedHostsForFieldChange(formKey, fieldId, ids, orgId);
        if (!dependents.hosts().isEmpty()) {
            Set<String> nextPath = new HashSet<>(path);
            nextPath.add(fieldId);
            refreshHosts(dependents, nextPath);
        }
    }

    private void refreshHosts(StatisticHostScope scope, Set<String> path) {
        // 1) 没捕到东西就是没影响任何统计字段
        if (scope == null || CollectionUtils.isEmpty(scope.hosts())) {
            return;
        }

        String originOrgId = OrganizationContext.getOrganizationId();
        OrganizationContext.setOrganizationId(scope.orgId());
        try {
            // 2) 按统计字段分组: 同一个字段的多条宿主记录共用一份刷新上下文。
            //    上下文只由「字段 + 宿主表单」决定, 与具体是哪条宿主数据无关(见 buildContext 与
            //    resolveScopeConditions 里那份模板的用法), 放到每条数据里重建会白跑几倍的字段查询 ——
            //    与 refreshFieldData「一页只建一次上下文」是同一条理由, 而写入是成批的、编辑是单条的。
            Map<String, List<HostRecord>> byField = scope.hosts().stream()
                    .collect(Collectors.groupingBy(host -> host.hostField().getId(), LinkedHashMap::new,
                            Collectors.toList()));

            for (List<HostRecord> group : byField.values()) {
                HostRecord first = group.getFirst();
                String fieldId = first.hostField().getId();
                if (path.contains(fieldId)) {
                    log.warn("统计字段循环引用，停止当前分支: orgId={}, fieldId={}, path={}", scope.orgId(), fieldId, path);
                    continue;
                }

                // 3) 判宿主还在不在: 一次 in 查询, 一个统计字段一次。全被同一次删除带走了就整组跳过,
                //    连上下文都不用建。
                Set<String> aliveHostIds;
                StatisticRefreshContext context;
                try {
                    aliveHostIds = readWithRetry(() -> existingHostIds(scope.orgId(), group), fieldId);
                    if (aliveHostIds.isEmpty()) {
                        continue;
                    }
                    context = buildContext(first.hostField(), first.hostDataTable());
                } catch (Exception e) {
                    log.error("检查宿主或构建统计字段刷新上下文失败: targetFormKey={}, hostFormKey={}, fieldId={}",
                            scope.targetFormKey(), first.hostFormKey(), first.hostField().getId(), e);
                    continue;
                }

                List<String> refreshed = new ArrayList<>();
                for (HostRecord host : group) {
                    if (!aliveHostIds.contains(host.hostDataId())) {
                        continue;
                    }
                    try {
                        // 4) 与其它入口共用同一份计算与写回口径
                        refreshOneRecord(context, host.hostDataId(), scope.orgId());
                        refreshed.add(host.hostDataId());
                    } catch (Exception e) {
                        // 5) 这条 catch 兜得住的是「算不出来」—— 建上下文、聚合查询失败都只影响这一条,
                        //    其余的照常刷。写回失败是另一回事: writeStatisticValue 上有 @Transactional,
                        //    它把外层事务标记成 rollback-only 之后这里再吞掉异常, 外层提交时仍会失败,
                        //    也就是说「写入与重算同生共死」。这是刻意的, 不要把这条注释当成更强的承诺。
                        log.error("关联数据变更/删除后刷新统计字段失败: targetFormKey={}, hostFormKey={}, fieldId={}, dataId={}",
                                scope.targetFormKey(), host.hostFormKey(), host.hostField().getId(),
                                host.hostDataId(), e);
                    }
                }
                refreshDependents(first.hostFormKey(), fieldId, refreshed, scope.orgId(), path);
            }
        } finally {
            OrganizationContext.setOrganizationId(originOrgId);
        }
    }

    /**
     * 一批宿主记录ID里还存在的那些, 用于刷新前剔掉已被级联删除的宿主。
     */
    private Set<String> existingHostIds(String orgId, List<HostRecord> hosts) {
        HostRecord first = hosts.getFirst();
        List<String> ids = hosts.stream().map(HostRecord::hostDataId).distinct().toList();
        if (ids.isEmpty()) {
            // 拼出来会是一条 `in ()`, 是语法错误; 调用方不会传空, 但这里不指望它
            return Collections.emptySet();
        }
        List<String> existing = extStatisticMapper.selectExistingDataIds(first.hostDataTable(), first.hostFormKey(),
                orgId, ids);
        return CollectionUtils.isEmpty(existing) ? Collections.emptySet() : new HashSet<>(existing);
    }

    /**
     * 刷新单条数据上的全部统计字段。
     * <p>
     * 各模块新增资源后调用, 与 {@link #refreshField} 的区别是这里一次性刷新该记录上的多个统计字段,
     * 而不是由用户指定某一个。
     * </p>
     * <p>
     * <b>调用方</b>(均为各模块 Service 的 {@code add} 方法, 在自身字段值与主记录落库之后):
     * </p>
     * <ul>
     * <li>{@code LeadService#add} / {@code CustomerService#add} / {@code CustomerContactService#add}</li>
     * <li>{@code OpportunityService#add} / {@code OpportunityQuotationService#add}</li>
     * <li>{@code ContractService#add} / {@code ContractInvoiceService#add}
     * / {@code ContractPaymentPlanService#add} / {@code ContractPaymentRecordService#add}</li>
     * <li>{@code OrderService#add} / {@code ProductService#add} / {@code ProductPriceService#add}</li>
     * <li>{@code FollowUpPlanService#add} / {@code FollowUpRecordService#add}</li>
     * </ul>
     * <p>
     * 自定义表单的 {@code CustomFormDataService#add} 不在其中: 自定义表单暂不支持统计字段。
     * </p>
     *
     * @param formKey 表单Key
     * @param dataId  新增数据的ID
     * @param orgId   组织ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void refreshDataStatisticFields(String formKey, String dataId, String orgId) {
        String hostDataTable = dataTable(formKey);

        // 2) 3) 取该表单的字段配置(走缓存)筛出统计字段, 一个都没有就直接返回 ——
        //    这是绝大多数表单的路径, 必须足够便宜, 否则每个模块的每次新增都要多花一次配置查询。
        List<StatisticField> fields = getStatisticFields(formKey, orgId);
        if (CollectionUtils.isEmpty(fields)) {
            return;
        }

        // 5) 不做数据权限校验: 这条数据是当前用户刚创建的; 存量批量刷新走的是系统身份(配置保存入口),
        //    手动刷新走 refreshField 的记录级校验, 三者边界要分清, 不要在这里重复校验(会拦掉合法的系统调用)。
        String originOrgId = OrganizationContext.getOrganizationId();
        OrganizationContext.setOrganizationId(orgId);
        try {
            for (StatisticField field : fields) {
                try {
                    // 构建不出来会抛, 由下面的 catch 兜住
                    StatisticRefreshContext context = buildContext(field, hostDataTable);
                    // 新建时尚无快照，后续生成快照时会读取已落库的统计值，避免锁定不存在的快照行。
                    context.newRecord = true;
                    // 4) 复用 refreshOneRecord, 不在这里另写一份聚合逻辑, 五个入口必须共用同一份计算口径。
                    //    6) 新建记录时统计目标通常为空(还没有目标数据指向本记录), 这一步的价值在于按
                    //    emptyResultMode 把空值落成 0 或空, 把字段值行先建出来, 避免详情页一直显示「未计算」。
                    refreshOneRecord(context, dataId, orgId);
                } catch (Exception e) {
                    // 7) 统计字段属于派生数据, 不允许因为算不出来而把「新建资源」这个主流程回滚掉
                    log.error("新增数据后刷新统计字段失败: formKey={}, fieldId={}, dataId={}",
                            formKey, field.getId(), dataId, e);
                }
            }
        } finally {
            OrganizationContext.setOrganizationId(originOrgId);
        }
    }

    /**
     * 手动刷新某条数据上的某个统计字段 (详情页/编辑页的刷新按钮)。
     * <p>
     * 接口为 {@code POST /field/statistic/refresh/{resourceId}/{fieldId}}。刷新的是「一条数据的一个统计值」:
     * 统计字段按宿主记录各算各的, 用户点刷新时看的就是当前这一条, 没有理由连带把整列重算一遍 ——
     * 存量数据的整体重算是保存配置时的事({@link #refreshOnConfigSave}), 两者不要混在一起。
     * </p>
     * <p>
     * 也因此这里不受「更新范围」的限制: 更新范围描述的是保存配置时存量数据算哪些,
     * 而用户在这一条记录上点刷新, 就是明确要求算这一条。
     * </p>
     *
     * @param fieldId    统计字段ID, 即 {@code sys_module_field.id}
     * @param resourceId 宿主表单的资源ID, 即要重算的那条记录
     * @param userId     用户ID
     * @param orgId      组织ID
     * @return 重算后落库的值, 返回 null 表示按空值处理(值行被清掉, 前端显示「-」)。
     *         回值给前端是为了免掉「刷新完再查一遍详情」, 不是让调用方拿它做判断。
     */
    @Transactional(rollbackFor = Exception.class)
    public BigDecimal refreshField(String fieldId, String resourceId, String userId, String orgId) {
        // 1) 登录态: 服务层不假设调用方一定来自 web 请求(定时补数/内部调用也会进来), 网关那层之外再兜一层。
        if (StringUtils.isBlank(userId)) {
            log.warn("统计字段手动刷新缺少用户信息: fieldId={}, orgId={}", fieldId, orgId);
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }

        // 2) 资源ID必须显式给出来。不能省成「按字段刷整列」: 那等于让任何一个有表单读权限的用户
        //    触发一次全组织范围的重算, 而且他看到的只是自己那条记录的值有没有变。
        if (StringUtils.isBlank(resourceId)) {
            log.warn("统计字段手动刷新缺少资源ID: fieldId={}, userId={}, orgId={}", fieldId, userId, orgId);
            throw new GenericException("资源ID不能为空");
        }

        // 3) 由字段ID反查字段配置与宿主表单。fieldId 是字段配置ID而不是字段值行ID:
        //    用户刷新的是「某个统计字段」在「某条数据」上的值, 由这两个参数共同定位。
        ModuleField moduleField = moduleFieldMapper.selectByPrimaryKey(fieldId);
        if (moduleField == null || !FieldType.STATISTIC.name().equals(moduleField.getType())) {
            log.warn("统计字段手动刷新失败, 字段不存在或类型不匹配: fieldId={}, userId={}, orgId={}", fieldId, userId, orgId);
            throw new GenericException("统计字段不存在");
        }
        ModuleForm moduleForm = moduleFormMapper.selectByPrimaryKey(moduleField.getFormId());

        // 4) 组织隔离: 字段配置必须属于当前组织, 否则换个组织传同一个 fieldId 就能刷到别人的数据。
        //    这是最关键的一层; 校验失败要留痕, 这是越权探测的痕迹。
        if (moduleForm == null || !Strings.CS.equals(moduleForm.getOrganizationId(), orgId)) {
            log.warn("统计字段手动刷新越权: fieldId={}, userId={}, orgId={}", fieldId, userId, orgId);
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        String formKey = moduleForm.getFormKey();
        String hostDataTable = dataTable(formKey);

        // 5) 权限: 不通过要抛异常而不是静默 return, 否则用户点了刷新没有任何反馈。
        //    校验的是「这条数据」而不是「这张表单」, 原因见 checkDataPermission。
        checkDataPermission(formKey, resourceId, userId, orgId);

        // 6) 字段配置走缓存, 与其它四个入口读的是同一份, 避免手动刷新用的配置和自动刷新不一致。
        StatisticField field = getStatisticFields(formKey, orgId).stream()
                .filter(item -> Strings.CS.equals(fieldId, item.getId()))
                .findFirst()
                .orElse(null);
        if (field == null) {
            log.warn("统计字段手动刷新失败, 表单配置里没有该字段: fieldId={}, formKey={}, orgId={}", fieldId, formKey, orgId);
            throw new GenericException("统计字段配置不存在");
        }

        // 7) 只重算这一条。复用 refreshOneRecord 而不是另写一份聚合, 五个入口必须共用同一份计算口径。
        //    构建不出来会抛, 不吞: 用户点了刷新就必须得到反馈, 不能静默什么都不做。
        StatisticRefreshContext context = buildContext(field, hostDataTable);
        BigDecimal value = refreshOneRecord(context, resourceId, orgId);
        refreshDependents(formKey, fieldId, List.of(resourceId), orgId, Set.of());
        return value;
    }

    // ------------------------------------------------------------------
    // 内部实现
    // ------------------------------------------------------------------

    /**
     * 从字段配置里筛出统计字段, 按字段ID建索引。
     */
    private Map<String, StatisticField> indexStatisticFields(List<BaseField> fields) {
        if (CollectionUtils.isEmpty(fields)) {
            return Collections.emptyMap();
        }
        return fields.stream()
                .filter(StatisticField.class::isInstance)
                .map(StatisticField.class::cast)
                .collect(Collectors.toMap(BaseField::getId, Function.identity(), (prev, next) -> next));
    }

    /**
     * 取某个表单上配置的全部统计字段。
     * <p>
     * 走 {@code ModuleFormCacheService} 的缓存配置, 不直连库: 这个调用在「新增数据」这条高频路径上,
     * 而且它同时是「有没有统计字段」的唯一判据。
     * </p>
     *
     * @return 统计字段列表, 没有时返回空集合
     */
    private List<StatisticField> getStatisticFields(String formKey, String orgId) {
        ModuleFormConfigDTO config = moduleFormCacheService.getConfig(formKey, orgId);
        if (config == null || CollectionUtils.isEmpty(config.getFields())) {
            return Collections.emptyList();
        }
        return config.getFields().stream()
                .filter(StatisticField.class::isInstance)
                .map(StatisticField.class::cast)
                .collect(Collectors.toList());
    }

    /**
     * 找出所有「统计目标就是 targetFormKey」的统计字段, 连同它们的宿主表单。
     * <p>
     * 统计字段只在宿主表单侧单向记录了「我统计谁」, 目标表单侧没有任何反向索引, 所以只能反过来找。
     * </p>
     * <p>
     * <b>为什么直接查字段表</b>: 反过来找的候选集合是「该组织的全部统计字段」, 这个集合很小
     * (每个都是设计器里手工配的), 一条按类型过滤的索引查询就能拿全, 而且拿到的一定是当前配置 ——
     * 表单配置保存时会把该表单的 {@code sys_module_field} 整表删掉重建, 字段表就是配置的镜像。
     * </p>
     * <p>
     * <b>为什么不用表单配置缓存</b>: 那条路要遍历十几个表单, 每个表单读一整份配置(Redis 往返 +
     * 反序列化全部字段), 而 {@link #refreshByRelatedDataChange} 挂在每条数据的新增/编辑路径上,
     * 这份开销会原样加到用户每次保存的延迟上。而它只是想问一句「有没有人统计我」,
     * 绝大多数时候答案是「没有」。
     * </p>
     */
    private List<StatisticFieldRef> findStatisticFieldsByTargetForm(String targetFormKey, String orgId) {
        List<StatisticFieldSourceDTO> sources = readWithRetry(() -> extStatisticMapper.selectStatisticFields(
                orgId, FieldType.STATISTIC.name(), Collections.emptySet()), targetFormKey);
        if (CollectionUtils.isEmpty(sources)) {
            return Collections.emptyList();
        }
        List<StatisticFieldRef> refs = new ArrayList<>();
        for (StatisticFieldSourceDTO source : sources) {
            // 查询涵盖整个组织，一个表单的旧配置不能中断其他表单的反查。
            BaseField baseField;
            try {
                baseField = JSON.parseObject(source.getProp(), BaseField.class);
            } catch (RuntimeException e) {
                log.warn("统计字段属性解析失败，跳过该字段: orgId={}, hostFormKey={}, fieldId={}, error={}",
                        orgId, source.getHostFormKey(), source.getFieldId(), e.getClass().getSimpleName());
                continue;
            }
            if (!(baseField instanceof StatisticField field) || StringUtils.isAnyBlank(source.getHostFormKey(),
                    source.getFieldId(), field.getRelatedFieldId(), field.getTargetFormId())) {
                log.warn("统计字段配置不完整，跳过该字段: orgId={}, hostFormKey={}, fieldId={}",
                        orgId, source.getHostFormKey(), source.getFieldId());
                continue;
            }
            // 「统计谁」只写在字段属性里, 只能逐条比对; 命中率极低, 不影响这条查询本身的开销
            if (Strings.CS.equals(targetFormKey, field.getTargetFormId())) {
                field.setId(source.getFieldId());
                refs.add(new StatisticFieldRef(source.getHostFormKey(), dataTable(source.getHostFormKey()), field));
            }
        }
        return refs;
    }

    /**
     * 缓存缺失时只回查关联字段，限定为当前组织目标表单的单选数据源，避免误用其他表单的同名字段。
     */
    private BaseField loadRelatedField(String targetFormKey, String orgId, String relatedId) {
        ModuleField field = moduleFieldMapper.selectByPrimaryKey(relatedId);
        if (field == null || !FieldType.DATA_SOURCE.name().equals(field.getType())) {
            return null;
        }
        ModuleForm form = moduleFormMapper.selectByPrimaryKey(field.getFormId());
        if (form == null || !orgId.equals(form.getOrganizationId()) || !targetFormKey.equals(form.getFormKey())) {
            return null;
        }
        DatasourceField relation = new DatasourceField();
        relation.setId(relatedId);
        relation.setType(field.getType());
        relation.setInternalKey(field.getInternalKey());
        return relation;
    }

    /**
     * 按统计配置允许的单选数据源解析关联。批量与单条使用相同的组织和表单约束。
     */
    private List<String> readRelatedIds(String formKey, String table, String orgId, Collection<String> ids,
            String fieldId, BaseField relation) {
        if (relation == null || !FieldType.DATA_SOURCE.name().equals(relation.getType())) {
            log.warn("统计关联字段不存在或类型已改变: orgId={}, targetFormKey={}, relatedFieldId={}", orgId, formKey, fieldId);
            return List.of();
        }
        String column = resolveBusinessKey(relation);
        if (column == null && relation.hasBusinessKey()) {
            log.warn("无法解析统计关联列: targetFormKey={}, relatedFieldId={}", formKey, fieldId);
            return List.of();
        }
        try {
            return readWithRetry(() -> extStatisticMapper.selectRelatedHostIds(table, formKey, orgId, ids,
                    fieldId, column), fieldId);
        } catch (DataRetrievalFailureException e) {
            // 只对结果读取失败拆分，避免连接不可用或 SQL 异常时把一个批次放大为数千次重试。
            if (ids.size() == 1) {
                throw e;
            }
            log.warn("批量查询统计关联失败，逐条读取: orgId={}, targetFormKey={}, relatedFieldId={}", orgId, formKey, fieldId, e);
            List<String> result = new ArrayList<>();
            for (String id : ids) {
                try {
                    result.addAll(extStatisticMapper.selectRelatedHostIds(table, formKey, orgId, List.of(id),
                            fieldId, column));
                } catch (DataRetrievalFailureException failure) {
                    log.error("读取统计关联失败: orgId={}, targetFormKey={}, relatedFieldId={}, dataId={}",
                            orgId, formKey, fieldId, id, failure);
                }
            }
            return result;
        }
    }

    /**
     * 按表单Key把字段配置按字段ID建索引, 用于按ID取某个字段的属性。
     */
    private Map<String, BaseField> toFieldMap(ModuleFormConfigDTO config) {
        if (config == null || CollectionUtils.isEmpty(config.getFields())) {
            return Collections.emptyMap();
        }
        return config.getFields().stream()
                .filter(field -> StringUtils.isNotBlank(field.getId()))
                .collect(Collectors.toMap(BaseField::getId, Function.identity(), (prev, next) -> next));
    }

    /**
     * 校验用户能不能刷新「这一条数据」上的统计字段。
     * <p>
     * 为什么不能只校验表单级读权限: 手动刷新是要落库的 —— 它会在宿主的字段值表里删掉旧值再插一条新值。
     * 只验表单权限的话, 一个只有「本人数据」数据范围的销售, 拿到别人的记录ID就能刷别人的统计值,
     * 顺带从返回结果里把那个值读出来。所以这里必须落到记录级。
     * </p>
     * <p>
     * 手动刷新与各模块的资源读取接口共用
     * {@link ResourcePermissionService#checkResourcePermission(String, String, String, String, String) 记录级权限校验}，
     * 统一检查角色权限、数据范围、审批状态，以及资源是否存在且属于当前组织。
     * </p>
     * <p>
     * 一件事只能传一个权限码, 而有的表单登记了多个可读权限(比如跟进记录就分了全部/本人等),
     * 用户只要拿到其中任意一个就算通过, 所以这里逐个试。
     * </p>
     *
     * @param formKey    宿主表单Key
     * @param resourceId 宿主资源ID
     * @param userId     用户ID
     * @param orgId      组织ID
     */
    private void checkDataPermission(String formKey, String resourceId, String userId, String orgId) {
        List<String> permissions = FORM_KEY_PERMISSIONS.get(formKey);
        if (CollectionUtils.isEmpty(permissions)) {
            // 没有登记权限点的表单不拦, 避免新增表单时这里静默变成「谁都刷不了」
            log.warn("表单未登记读权限点, 手动刷新只做登录态校验: formKey={}, userId={}", formKey, userId);
            return;
        }
        for (String permission : permissions) {
            try {
                resourcePermissionService.checkResourcePermission(permission, resourceId, formKey, userId, orgId);
                return;
            } catch (GenericException e) {
                // 这个权限点不通过就试下一个(多个权限点是「或」的关系)。
                // 但只吞「不通过」这一种: 别的错误码意味着校验本身没跑通(资源提供者缺失之类),
                // 那不是用户没权限, 当成不通过会把人引到错误的排查方向上。
                if (!CrmHttpResultCode.FORBIDDEN.equals(e.getErrorCode())) {
                    throw e;
                }
            }
        }
        log.warn("统计字段手动刷新越权: formKey={}, resourceId={}, userId={}, orgId={}, 已试权限点={}",
                formKey, resourceId, userId, orgId, permissions);
        throw new GenericException(CrmHttpResultCode.FORBIDDEN);
    }

    /**
     * 配置指纹: 只包含「会影响统计结果」的属性。
     * <p>
     * 字段标题、描述、字段权限、移动端、字段宽度这些纯展示属性不参与比较,
     * 改个标题不应该触发全表重算。
     * </p>
     * <p>
     * {@code updateScope / updateScopeCondition} 必须参与: 用户把更新范围从「不计算」改成「全部计算」,
     * 这个动作本身就是在要求刷新, 排除掉会出现「改了更新范围却什么都没发生」。
     * </p>
     */
    private String configFingerprint(StatisticField field) {
        return String.join("|",
                StringUtils.defaultString(field.getTargetFormId()),
                StringUtils.defaultString(field.getRelatedFieldId()),
                StringUtils.defaultString(field.getStatisticType()),
                StringUtils.defaultString(field.getStatisticFieldId()),
                StringUtils.defaultString(field.getAvgEmptyValueMode()),
                StringUtils.defaultString(field.getEmptyResultMode()),
                StringUtils.defaultString(field.getDataScope()),
                StringUtils.defaultString(JSON.toJSONString(field.getCombineSearch())),
                StringUtils.defaultString(field.getUpdateScope()),
                StringUtils.defaultString(JSON.toJSONString(field.getUpdateScopeCondition())));
    }

    /**
     * 构建一个统计字段的刷新上下文。
     * <p>
     * 字段配置本身有毛病(目标表单不支持、关联字段被删之类)时直接抛:
     * 批量刷新的四个入口都在按字段的 try/catch 里, 会把这一个字段记下来继续跑别的;
     * 手动刷新不吞, 让用户看到原因。
     * </p>
     *
     * @return 刷新上下文, 不为 null
     */
    private StatisticRefreshContext buildContext(StatisticField field, String hostDataTable) {
        String targetFormKey = field.getTargetFormId();

        StatisticRefreshContext context = new StatisticRefreshContext();
        context.field = field;
        context.hostDataTable = hostDataTable;
        context.targetFormKey = targetFormKey;
        context.relatedFieldId = field.getRelatedFieldId();
        // 关联字段也有两种存法, 与下面被统计字段的判断完全对称:
        // 数据源字段如果是标准模块上的「客户」「合同」这类业务字段, 关联关系就落在主表列上
        // (商机的「客户」是 customer_id), 字段值表里没有它的行 —— 拿字段值表去 join 恒关联不到数据。
        // 认出来就能整条语句都不碰字段值表, 认不出来(用户自建的数据源字段)才回落到字段值表。
        context.relatedBusinessKey = resolveBusinessKey(field.getRelatedFieldId());
        context.statisticFieldId = field.isCount() ? null : field.getStatisticFieldId();
        context.statisticType = StringUtils.defaultIfBlank(field.getStatisticType(), StatisticType.SUM.name());
        // AVG 遇到空值: SKIP 不计入分母(等于 SQL 的 avg 默认行为), DEFAULT_ZERO 则当 0 计入
        context.avgSkipEmpty = enumValue(StatisticEmptyValueMode.class,
                field.getAvgEmptyValueMode()) == StatisticEmptyValueMode.SKIP;
        context.emptyResultMode = field.getEmptyResultMode();
        if (!field.isCount()) {
            // 被统计字段的值也有两种存法, 取值的 SQL 也不一样:
            // 业务字段(商机金额、合同金额这类定义在主表上的标准字段)的值在目标表单主表的列上,
            // 字段值表里压根没有它的行; 自定义字段的值才在字段值表里。
            // 不区分的话, 统计业务字段会被当成自定义字段去 join 一个不存在的值行, SUM/AVG 恒为空。
            context.statisticBusinessKey = resolveBusinessKey(field.getStatisticFieldId());
        }

        // 统计范围: 「全部」不过滤, 「符合条件」按配置的条件过滤目标表单里关联过来的数据。
        // 配置里存的是筛选弹窗的「字段对字段」结构, 先转成列表页高级搜索的 CombineSearch;
        // 再把「右值取自宿主字段」的条件解析成取值方式, 真正拼成 SQL 条件是逐条数据做的,
        // 原因见 resolveScopeConditions。
        context.scopeCondition = new CombineSearch();
        context.scopeRefSources = Collections.emptyMap();
        if (enumValue(StatisticDataScope.class, field.getDataScope()) == StatisticDataScope.CONDITION) {
            Map<String, HostValueSource> refSources = new HashMap<>();
            context.scopeCondition = scopeCondition(
                    StatisticConditionConverter.toCombineSearch(field.getCombineSearch()), field.getId(), refSources);
            context.scopeRefSources = refSources;
        }
        return context;
    }

    /**
     * 预处理统计范围条件(统计范围 = 「符合条件」)。
     * <p>
     * 入参是已经转好的 {@link CombineSearch}, 与列表页高级搜索、与「更新范围条件」完全同构,
     * 区别只在 {@code name} 指的是「目标表单」上的字段 —— 过滤的是目标表单里关联过来的哪些数据,
     * 而不是宿主的哪些数据要算(那是更新范围的事)。所以除了右值的来源, 这里不做任何结构转换;
     * 配置里那份「字段对字段」结构的转换在调用点, 由
     * {@link StatisticConditionConverter#toCombineSearch} 完成。
     * </p>
     * <p>
     * <b>右值取自宿主记录时</b>: 保存配置的时候宿主记录还不存在, 拿不到值, 配置里只能存一个引用
     * ({@code value} 是 {@code {"refFieldId": 宿主字段ID}} 这样的对象)。这里把引用解析成
     * 「去宿主表单的哪一列取值」, 路子与 {@link #resolveBusinessKey(String)} 一致:
     * 业务字段的值在宿主主表列上, 自定义字段的值在字段值表里, 还要再分是不是大字段。
     * 认错一种就会恒取不到值, 条件被丢掉, 统计值静默偏大。
     * </p>
     * <p>
     * 引用字段不存在(被删了)时整条条件丢掉: 与前端数据源候选项的口径一致, 取不到值就筛掉,
     * 不拼 {@code col = null} 这种恒不成立的条件。
     * </p>
     * <p>
     * {@link ConditionFilterUtils#parseCondition(BaseCondition, String) 解析条件}时会用到当前记录的右值。
     * 为避免逐条重建目标表单配置，这里只确定右值来源，留到 {@link #resolveScopeConditions} 再解析。
     * </p>
     *
     * @param combineSearch 统计范围条件, 已由 {@link StatisticConditionConverter} 从配置的弹窗结构转好
     * @param fieldId       统计字段ID, 仅用于日志
     * @param refSources    出参: 引用字段ID -> 它在宿主表单上的取值方式
     * @return 引用字段仍存在的条件; 配置为空时返回空条件(等同于不过滤)
     */
    private CombineSearch scopeCondition(CombineSearch combineSearch, String fieldId,
            Map<String, HostValueSource> refSources) {
        if (combineSearch == null || CollectionUtils.isEmpty(combineSearch.getConditions())) {
            // 保存时校验过「符合条件」必须带条件, 但历史数据或直接改库可能破坏这个前提
            log.warn("统计范围声明为「符合条件」却没有任何条件, 按不过滤处理: fieldId={}", fieldId);
            return new CombineSearch();
        }

        List<FilterCondition> conditions = new ArrayList<>(combineSearch.getConditions().size());
        for (FilterCondition condition : combineSearch.getConditions()) {
            String refFieldId = refFieldId(condition.getValue());
            if (refFieldId != null && !refSources.containsKey(refFieldId)) {
                HostValueSource source = resolveRefSource(refFieldId);
                if (source == null) {
                    // 引用字段被删了, 这条条件取不到值。丢掉并留痕: 留着会拼出恒不成立的条件,
                    // 统计值偏小, 而且从结果上看不出是配置问题。
                    log.warn("统计范围条件的取值字段不存在, 已忽略该条件: fieldId={}, refFieldId={}", fieldId, refFieldId);
                    continue;
                }
                refSources.put(refFieldId, source);
            }
            // 条件对象本身不改, 逐条数据时各复制一份再换右值 —— 一页数据是并行刷的, 共用同一个上下文
            conditions.add(condition);
        }

        CombineSearch scope = new CombineSearch();
        scope.setSearchMode(combineSearch.getSearchMode());
        scope.setConditions(conditions);
        return scope;
    }

    /**
     * 取条件右值里的引用字段ID。
     * <p>
     * 右值取自宿主记录时存的是一个对象, 其余情况是普通字面量, 靠这一点区分。
     * </p>
     * <p>
     * 之所以塞在 {@code value} 里而不是给 {@link FilterCondition} 加字段:
     * 那个类是列表页高级搜索共用的, 加一个只在统计字段里有意义的字段会污染其它场景;
     * 而条件里的值本来就是 {@code Object}, 存一个引用对象不破坏任何既有解析。
     * </p>
     *
     * @return 引用字段ID; 右值是字面量时返回 null
     */
    private static String refFieldId(Object value) {
        return value instanceof Map<?, ?> ref ? stringValue(ref.get(REF_FIELD_ID)) : null;
    }

    /**
     * 解析一个引用字段在宿主表单上的取值方式。
     *
     * @return 取值方式; 字段不存在时返回 null (调用方会丢掉这条条件)
     */
    private HostValueSource resolveRefSource(String refFieldId) {
        ModuleField hostField = moduleFieldMapper.selectByPrimaryKey(refFieldId);
        if (hostField == null) {
            return null;
        }
        // 主表列名判 null 会让取值回落到字段值表, 与统计聚合的取值口径一致
        return new HostValueSource(businessKeyOf(hostField.getInternalKey(), refFieldId), refFieldId,
                BaseField.isBlob(hostField.getType()));
    }

    /**
     * 把统计范围条件解析成可以直接拼 SQL 的形式, 右值按当前这条数据现取。
     * <p>
     * 字段间比较的右值随宿主记录变化，因此需要逐条调用
     * {@link ConditionFilterUtils#parseCondition(BaseCondition, String) 条件解析方法}，
     * 使统计范围与列表页、数据源候选项的过滤规则一致。
     * </p>
     * <p>
     * <b>右值取不到时整条条件丢掉</b>: 与前端数据源候选项的口径一致 ——
     * 那边也是取不到值就把这条条件筛掉({@code dataSource.vue} 的 {@code getParams})。
     * 不丢的话会拼出 {@code col = null} 这种恒不成立的条件, 统计值偏小, 而且看不出是配置问题。
     * 这是一个刻意的取舍: 它和列表页一致, 但「匹配字段」为空时确实等价于「不过滤」。
     * </p>
     * <p>
     * <b>注意</b>: 成员字段条件里的 {@code CURRENT_USER} 由 {@code ConditionFilterUtils} 换成当前登录用户,
     * 而批量刷新跑在线程池里拿不到会话, 会被换成 null(条件失效)。更新范围条件走的是同一个方法,
     * 两边行为一致。
     * </p>
     *
     * @return 解析后的条件; 没有条件时返回一个空的 CombineSearch(等同于不过滤), 不为 null ——
     *         各表单的条件片段里都写着 {@code ${conditions}.size() > 0}, 传 null 会直接抛。
     */
    private CombineSearch resolveScopeConditions(StatisticRefreshContext context, String dataId) {
        if (CollectionUtils.isEmpty(context.scopeCondition.getConditions())) {
            return new CombineSearch();
        }

        List<FilterCondition> conditions = new ArrayList<>(context.scopeCondition.getConditions().size());
        for (FilterCondition condition : context.scopeCondition.getConditions()) {
            FilterCondition resolved = copyOf(condition);
            String refFieldId = refFieldId(condition.getValue());
            if (refFieldId != null) {
                // 引用宿主字段的条件: 值换成这条数据自己的值。其余字段(name/operator/type/multipleValue)
                // 描述的是「拿目标表单的哪一列怎么比」, 对同一条统计字段的所有数据都一样, 原样带过去。
                resolved.setValue(
                        readHostFieldValue(context.hostDataTable, context.scopeRefSources.get(refFieldId), dataId));
            }
            conditions.add(resolved);
        }

        CombineSearch combineSearch = new CombineSearch();
        combineSearch.setSearchMode(context.scopeCondition.getSearchMode());
        combineSearch.setConditions(conditions);
        BaseCondition baseCondition = new BaseCondition();
        baseCondition.setCombineSearch(combineSearch);
        // formKey 传目标表单: name 是目标表单上的字段, 物理列名、显示字段要 join 哪张主表都由它决定。
        // 依赖组织上下文, 调用方已经设置好。
        ConditionFilterUtils.parseCondition(baseCondition, context.targetFormKey);
        // 返回解析后的那份: 它已经是各表单条件片段要的形态 —— 字段名是驼峰的业务键或字段ID、customField /
        // blob / refFiled 这些标志位都已填好。这里不能再把业务键转成下划线列名: 各表单的 condition 片段
        // 是按驼峰名匹配的(condition.name == 'followTime'), 一转就全都命中不了, 会静默落到按字段值表查的分支上。
        // getConditions() 会再按 valid() 过一遍, 值取不到的条件(以及相对时间解析后为空的)在这里被丢掉。
        return baseCondition.getCombineSearch();
    }

    /**
     * 复制一份条件对象。
     * <p>
     * 逐条数据都要换右值, 而上下文里那份模板是一页数据并行共用的 ——
     * 就地改会把上一条数据的条件带到下一条上, 值会串。
     * </p>
     */
    private static FilterCondition copyOf(FilterCondition condition) {
        FilterCondition copy = new FilterCondition();
        copy.setName(condition.getName());
        copy.setOperator(condition.getOperator());
        copy.setType(condition.getType());
        copy.setMultipleValue(condition.getMultipleValue());
        copy.setValue(condition.getValue());
        copy.setContainChildIds(condition.getContainChildIds());
        return copy;
    }

    /**
     * 读宿主记录上某个字段的值, 作为统计范围条件的右值。
     * <p>
     * 与 {@link #readRelatedIds} 是同一个路子: 业务字段读主表列, 自定义字段读字段值表。
     * </p>
     *
     * @return 字段值; 字段没有值或行不存在时返回 null
     */
    private String readHostFieldValue(String hostDataTable, HostValueSource source, String dataId) {
        if (source == null) {
            // 构建上下文时已经把取不到值的条件筛掉了, 走到这里说明映射缺了条目, 属于内部不一致
            log.warn("统计范围条件找不到取值方式, 按取不到值处理: dataId={}", dataId);
            return null;
        }
        if (source.column() != null) {
            return extStatisticMapper.selectBusinessFieldValue(hostDataTable, source.column(), dataId);
        }
        return extStatisticMapper.selectFieldValue(
                hostDataTable + FIELD_TABLE_SUFFIX, hostDataTable + BLOB_TABLE_SUFFIX,
                source.fieldId(), dataId, source.blob());
    }

    /**
     * 查一个字段ID对应的业务字段主表列名。
     * <p>
     * 直接查字段表的 {@code internal_key} 再走 {@link BusinessModuleField} 的闭集映射,
     * 而不是读目标表单的配置: 配置里没带这个信息(下发配置时才由
     * {@code ModuleFormService#setFieldBusinessParam} 补上), 而且这里每次刷新只问一次,
     * 用主键定位一行比重建整份配置便宜得多。
     * </p>
     *
     * @return 主表列名; 字段不存在、没有 internalKey 或不是业务字段时返回 null(按自定义字段处理)
     */
    private String resolveBusinessKey(String fieldId) {
        if (StringUtils.isBlank(fieldId)) {
            return null;
        }
        ModuleField moduleField = moduleFieldMapper.selectByPrimaryKey(fieldId);
        if (moduleField == null) {
            // 字段可能刚被删掉: 返回 null 会退化去查字段值表, 查不到值, 结果按空值规则落库
            log.warn("字段不存在, 按自定义字段处理: fieldId={}", fieldId);
            return null;
        }
        return businessKeyOf(moduleField.getInternalKey(), fieldId);
    }

    /**
     * 从字段配置里直接取业务字段的主表列名。
     * <p>
     * 字段配置已经带着 {@code internalKey}(由 {@code ModuleFormService#getAllFields} 从字段表补齐),
     * 所以这条路径不用再查一次库。
     * </p>
     */
    private String resolveBusinessKey(BaseField field) {
        return businessKeyOf(field.getInternalKey(), field.getId());
    }

    /**
     * 把字段的 {@code internalKey} 映射成业务字段的主表列名。
     * <p>
     * 枚举里写的是驼峰({@code planAmount}), 主表列是下划线({@code plan_amount}), 必须过一次
     * {@link CaseFormatUtils#camelToUnderscore} —— 直接用枚举值会拼出 {@code t.`planAmount`} 这样的语句,
     * 单测拿 {@code amount} 这种单单词列名跑是发现不了的, 要到「计划回款金额」「回款金额」上才会报
     * Unknown column。{@code ConditionFilterUtils} 解析筛选条件时走的也是同一个转换。
     * </p>
     * <p>
     * 列名会被拼进 SQL 的列名位置, 虽然 {@link BusinessModuleField} 是闭集, 这里仍然卡一道字符集,
     * 避免以后有人把外部输入接到这个参数上。
     * </p>
     *
     * @param internalKey 字段表的 internal_key
     * @param fieldId     字段ID, 仅用于日志
     * @return 主表列名; 不是业务字段或列名不合法时返回 null(按自定义字段处理)
     */
    private String businessKeyOf(String internalKey, String fieldId) {
        BusinessModuleField businessField = BusinessModuleField.ofKey(internalKey);
        if (businessField == null) {
            return null;
        }
        String column = CaseFormatUtils.camelToUnderscore(businessField.getBusinessKey());
        if (!COLUMN_NAME_PATTERN.matcher(column).matches()) {
            log.error("业务字段的列名不合法, 按自定义字段处理: fieldId={}, column={}", fieldId, column);
            return null;
        }
        return column;
    }

    /**
     * 解析宿主表单的更新范围条件。
     * <p>
     * 配置里存的是设计器筛选弹窗的「字段对字段」结构, 与统计范围条件同一套
     * (见 {@link StatisticConditionConverter}), 所以先转成高级搜索的 {@link CombineSearch},
     * 再复用列表页同一套解析。
     * </p>
     * <p>
     * <b>弹窗的「匹配字段」在这里只能丢掉</b>: 更新范围是在一条 SQL 里对整个宿主表判定的
     * (右值不随数据变, 所以条件只解析一次), 没有统计范围那种「逐条数据现取右值」的机会,
     * 右值引用变不成谓词。丢的时候必须留痕 —— 不丢的话右值会以 Map 的形式进到绑定参数里,
     * 刷新直接报错, 而配置和日志里都看不出是哪条条件的问题。
     * </p>
     *
     * @return 解析并补全后的 CombineSearch; 条件为空时返回一个空的 CombineSearch (等同于不过滤)
     */
    private CombineSearch parseHostCondition(Map<String, Object> rawCondition, String hostFormKey) {
        if (rawCondition == null || rawCondition.isEmpty()) {
            // 保存时有校验兜底(updateScope = CONDITION 必须有条件), 但历史数据或直接改库可能破坏这个前提
            log.warn("统计字段更新范围声明为「符合条件」却没有任何条件, 按不过滤处理: formKey={}", hostFormKey);
            return new CombineSearch();
        }

        CombineSearch combineSearch = StatisticConditionConverter.toCombineSearch(rawCondition);
        List<FilterCondition> usable = new ArrayList<>();
        for (FilterCondition condition : combineSearch.getConditions()) {
            // 右值是对象 = 弹窗里的「匹配字段」留下的取值引用。按结构判断而不是按 refFieldId 有没有值判断:
            // 右侧字段被选空的引用(操作符选「为空」时前端允许)一样是引用, 一样变不成谓词。
            if (condition.getValue() instanceof Map) {
                log.warn("统计字段更新范围不支持「匹配字段」条件, 已忽略该条件: formKey={}, field={}",
                        hostFormKey, condition.getName());
                continue;
            }
            usable.add(condition);
        }
        if (usable.isEmpty()) {
            log.warn("统计字段更新范围的条件没有一条能用在 SQL 里, 按不过滤处理: formKey={}", hostFormKey);
            return new CombineSearch();
        }
        combineSearch.setConditions(usable);

        BaseCondition baseCondition = new BaseCondition();
        baseCondition.setCombineSearch(combineSearch);
        // parseCondition 内部会按 formKey 自己取表单配置(依赖组织上下文, 调用方已经设置),
        // 把 FilterCondition 补全成 FilterDBCondition, 并处理 DYNAMICS 这类相对时间条件 ——
        // 不自己实现一遍才不会和列表页产生口径差。
        ConditionFilterUtils.parseCondition(baseCondition, hostFormKey);
        return combineSearch;
    }

    /**
     * 等待一个分页任务结束, 异常不外抛, 只记日志。
     */
    private RefreshResult await(Future<RefreshResult> future) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new RefreshResult(0, 0);
        } catch (Exception e) {
            log.error("统计字段分页刷新失败", e);
            return new RefreshResult(0, 0);
        }
    }

    private static <E extends Enum<E>> E enumValue(Class<E> enumClass, String name) {
        if (StringUtils.isBlank(name)) {
            return null;
        }
        try {
            return Enum.valueOf(enumClass, name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * 一页的刷新结果。
     */
    private record RefreshResult(int success, int failed) {
    }

    /**
     * 统计范围条件里「右值取自宿主记录的某个字段」时, 去宿主表单的哪儿取值。
     * <p>
     * 按字段ID查一次字段表得到, 而不是读宿主表单配置: 一个统计字段每次刷新只解析一次引用,
     * 用主键定位一行比重建整份表单配置便宜得多。
     * </p>
     *
     * @param column  引用字段是业务字段时它在宿主主表上的列名, 否则为 null
     * @param fieldId 引用字段ID, 仅 {@code column} 为 null 时有意义
     * @param blob    引用字段是否是大字段, 决定读字段值表还是大字段值表
     */
    private record HostValueSource(String column, String fieldId, boolean blob) {
    }

    /**
     * 取字符串形式的配置值 (JSON 反序列化出来的可能是任何类型)。
     */
    private static String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    /**
     * 一个统计字段 + 它所在的宿主表单。
     * <p>
     * 「统计目标是谁」写在统计字段自己的配置里, 但刷新时要算的列在宿主表单上,
     * 所以反查出来时必须把宿主表单一起带上, 否则拿到字段也不知道该刷哪张表。
     * </p>
     *
     * @param hostFormKey   宿主表单Key
     * @param hostDataTable 宿主表单数据表名
     * @param field         统计字段配置
     */
    private record StatisticFieldRef(String hostFormKey, String hostDataTable, StatisticField field) {
    }

    /**
     * 目标数据被变更/删除之前预先捕获下来的重算范围。
     * <p>
     * 这是个只有 {@link StatisticFieldService} 能解读的不透明句柄: 调用方拿到之后原样传回来即可,
     * 不需要(也不该)去读里面的内容。之所以要有个类型而不是分散的那几个参数, 是因为捕获与重算
     * 两个阶段之间隔着写入语句, 中间还可能有级联删除改动数据库 —— 参数越少越不容易传错。
     * </p>
     * <p>
     * orgId 存在句柄里而不是重算时再传一遍: 两个阶段必须同组织, 多一个入参就多一次传错的机会。
     * </p>
     * <p>
     * 字段名刻意避开 target: 这个类里 {@code target*} 一律指「被改/被删的那一方」
     * ({@code targetFormKey} / {@code targetDataId}), 而这里是反过来要重算的宿主侧。
     * </p>
     *
     * @param targetFormKey  被改/被删数据所属表单Key, 仅用于日志
     * @param orgId          组织ID
     * @param changedFieldId 本次改动的字段ID, 只有批量编辑给得出(一次只改一个字段),
     *                       删除与单条编辑为 null 即不按字段过滤; 见
     *                       {@link #captureRelatedHostsForFieldChange}
     * @param hosts          待重算的宿主记录, 已按 (统计字段, 宿主记录) 去重
     */
    public record StatisticHostScope(String targetFormKey, String orgId, String changedFieldId,
            List<HostRecord> hosts) {

        /**
         * 删除与单条编辑用的构造。
         * <p>
         * 这两条路径说不出「改的是哪个字段」(删除没有字段, 单条编辑一次写一整组), 也就没有字段过滤。
         * </p>
         */
        public StatisticHostScope(String targetFormKey, String orgId, List<HostRecord> hosts) {
            this(targetFormKey, orgId, null, hosts);
        }
    }

    /**
     * 一条待重算的宿主记录。
     * <p>
     * 把统计字段与宿主记录ID绑在一起: 同一次变更/删除会影响多个统计字段, 也可能影响多条宿主记录,
     * 刷新阶段要的是这两个的组合, 而不是两张独立的表。
     * </p>
     * <p>
     * 之所以是 record: 捕获阶段按它去重(值相等即同一个宿主), 变更路径还要拿变更前、变更后的两份
     * 求并集, 靠的就是这里没写 {@code equals} 而是用编译期生成的按值比较。
     * </p>
     *
     * @param hostFormKey   宿主表单Key, 用于日志
     * @param hostDataTable 宿主表单数据表名, 同时用于判断宿主是否已被级联删除
     * @param hostField     宿主表单上的统计字段配置
     * @param hostDataId    宿主记录ID
     */
    public record HostRecord(String hostFormKey, String hostDataTable, StatisticField hostField,
            String hostDataId) {
    }

    /**
     * 单个统计字段的刷新上下文, 构建一次后在一批数据上复用。
     */
    static final class StatisticRefreshContext {

        private StatisticField field;
        private String hostDataTable;
        private boolean newRecord;
        /**
         * 目标表单Key。
         * <p>
         * 解析统计范围条件时要用: 左字段是目标表单上的字段, 物理列名、显示字段要 join 哪张主表,
         * 都得按目标表单的表单配置来。
         * </p>
         */
        private String targetFormKey;
        private String relatedFieldId;
        /** 关联字段是业务字段时, 它在目标表单主表上的列名; 是自定义字段时为 null。为 null 时 SQL 才去 join 字段值表。 */
        private String relatedBusinessKey;
        /**
         * 被统计字段ID(数值/计算/统计字段), COUNT 时为 null。
         * <p>
         * 只用于 join 字段值表, 取不取值由 {@link #statisticBusinessKey} 决定。
         * </p>
         */
        private String statisticFieldId;
        /**
         * 被统计字段是业务字段时, 它在目标表单主表上的列名; 不是业务字段时为 null。
         * <p>
         * 业务字段的值在主表的列上, 字段值表里没有它的行, 所以有列名时就不能再去 join 字段值表 ——
         * 两个字段在 SQL 里是互斥的两条分支。
         * </p>
         */
        private String statisticBusinessKey;
        private String statisticType;
        private boolean avgSkipEmpty;
        private String emptyResultMode;
        /**
         * 统计范围条件(统计范围 = 「符合条件」); 「全部」时是空条件。
         * <p>
         * 存的是配置里的原始形态而不是解析后的 SQL 形态, 因为右值可能取自宿主记录、要按每条宿主数据现取,
         * 见 {@link #resolveScopeConditions}。这里只把「引用字段去哪儿取值」提前解析好放在
         * {@link #scopeRefSources} 里。这份条件是只读的, 每条数据各复制一份再换右值。
         * </p>
         */
        private CombineSearch scopeCondition;
        /**
         * 引用字段ID -> 它在宿主表单上的取值方式, 即 {@link #scopeCondition} 里那些右值取自宿主记录的条件。
         */
        private Map<String, HostValueSource> scopeRefSources;
    }
}
