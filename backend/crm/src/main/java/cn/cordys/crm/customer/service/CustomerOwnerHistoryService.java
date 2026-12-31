package cn.cordys.crm.customer.service;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.UserDeptDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.domain.CustomerOwner;
import cn.cordys.crm.customer.dto.request.CustomerBatchTransferRequest;
import cn.cordys.crm.customer.dto.response.CustomerOwnerListResponse;
import cn.cordys.crm.customer.mapper.ExtCustomerOwnerMapper;
import cn.cordys.crm.system.constants.DictModule;
import cn.cordys.crm.system.domain.Dict;
import cn.cordys.crm.system.domain.DictConfig;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 维护客户负责人历史，按当前记录归属校验读取范围。
 */
@Service
@Transactional(rollbackFor = Exception.class)
public class CustomerOwnerHistoryService {
    @Resource
    private BaseMapper<CustomerOwner> customerOwnerMapper;
    @Resource
    private BaseService baseService;
    @Resource
    private ExtCustomerOwnerMapper extCustomerOwnerMapper;
    @Resource
    private BaseMapper<DictConfig> dictConfigMapper;
    @Resource
    private BaseMapper<Dict> dictMapper;
    @Resource
    private BaseMapper<Customer> customerMapper;
    @Lazy
    @Resource
    private PoolCustomerService poolCustomerService;
    @Lazy
    @Resource
    private ResourcePermissionService resourcePermissionService;

    /**
     * 按客户详情权限查询历史。记录不存在或不属于当前组织时，保持空列表语义。
     */
    public List<CustomerOwnerListResponse> list(String customerId, String userId, String orgId) {
        Customer customer = customerMapper.selectByPrimaryKey(customerId);
        if (customer == null || StringUtils.isAnyBlank(userId, orgId) || !orgId.equals(customer.getOrganizationId())) {
            return List.of();
        }
        if (Boolean.TRUE.equals(customer.getInSharedPool())) {
            if (StringUtils.isBlank(customer.getPoolId())) {
                throw new GenericException(CrmHttpResultCode.FORBIDDEN);
            }
            if (!resourcePermissionService.hasApprovalViewPermission(customerId, userId, orgId,
                    FormKey.CUSTOMER.getKey())) {
                resourcePermissionService.checkPermission(PermissionConstants.CUSTOMER_MANAGEMENT_POOL_READ);
                poolCustomerService.checkPoolMember(customer.getPoolId(), userId, orgId);
            }
        } else {
            resourcePermissionService.checkResourcePermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                    customerId, FormKey.CUSTOMER.getKey(), userId, orgId);
        }

        var wrapper = new LambdaQueryWrapper<CustomerOwner>();
        wrapper.eq(CustomerOwner::getCustomerId, customerId);
        wrapper.orderByDesc(CustomerOwner::getEndTime);
        List<CustomerOwner> owners = customerOwnerMapper.selectListByLambda(wrapper);
        return buildListData(orgId, owners);
    }

    private List<CustomerOwnerListResponse> buildListData(String orgId, List<CustomerOwner> owners) {
        if (CollectionUtils.isEmpty(owners)) {
            return List.of();
        }
        Set<String> userIds = new HashSet<>();
        Set<String> ownerIds = new HashSet<>();
        Set<String> reasonIds = new HashSet<>();

        for (CustomerOwner owner : owners) {
            userIds.add(owner.getOwner());
            userIds.add(owner.getOperator());
            ownerIds.add(owner.getOwner());
            reasonIds.add(owner.getReasonId());
        }

        Map<String, UserDeptDTO> userDeptMap = baseService.getUserDeptMapByUserIds(new ArrayList<>(ownerIds), orgId);

        Map<String, String> userNameMap = baseService.getUserNameMap(userIds);

        List<Dict> dictList = dictMapper.selectByIds(new ArrayList<>(reasonIds));
        var dictNameMap = dictList.stream().collect(Collectors.toMap(Dict::getId, Dict::getName));

        var configLambdaQueryWrapper = new LambdaQueryWrapper<DictConfig>();
        configLambdaQueryWrapper.eq(DictConfig::getModule, DictModule.CUSTOMER_POOL_RS.name())
                .eq(DictConfig::getOrganizationId, orgId);
        List<DictConfig> configs = dictConfigMapper.selectListByLambda(configLambdaQueryWrapper);

        var showReason = CollectionUtils.isNotEmpty(configs) && configs.getFirst().getEnabled();
        return owners
                .stream()
                .map(item -> {
                    CustomerOwnerListResponse customerOwner = BeanUtils.copyBean(new CustomerOwnerListResponse(), item);
                    UserDeptDTO userDeptDTO = userDeptMap.get(customerOwner.getOwner());
                    if (userDeptDTO != null) {
                        customerOwner.setDepartmentId(userDeptDTO.getDeptId());
                        customerOwner.setDepartmentName(userDeptDTO.getDeptName());
                    }
                    if (!showReason) {
                        customerOwner.setReasonId(null);
                        customerOwner.setReasonName(null);
                    } else {
                        customerOwner.setReasonName(dictNameMap.get(customerOwner.getReasonId()));
                    }
                    customerOwner.setOwnerName(userNameMap.get(customerOwner.getOwner()));
                    customerOwner.setOperatorName(userNameMap.get(customerOwner.getOperator()));
                    return customerOwner;
                }).toList();
    }

    public CustomerOwner add(Customer customer, String userId, Boolean addReason) {
        CustomerOwner customerOwner = new CustomerOwner();
        customerOwner.setOwner(customer.getOwner());
        customerOwner.setOperator(userId);
        customerOwner.setCustomerId(customer.getId());
        customerOwner.setCollectionTime(customer.getCollectionTime());
        customerOwner.setEndTime(System.currentTimeMillis());
        if (addReason && StringUtils.isNotBlank(customer.getReasonId())
                && !Strings.CS.equals(customer.getReasonId(), "system")) {
            customerOwner.setReasonId(customer.getReasonId());
        }
        customerOwner.setId(IDGenerator.nextStr());
        customerOwnerMapper.insert(customerOwner);
        return customerOwner;
    }

    public void batchAdd(CustomerBatchTransferRequest transferRequest, String userId) {
        extCustomerOwnerMapper.batchAdd(transferRequest, userId);
    }

    /**
     * 删除转移写入的那条负责人变更记录
     * <p>
     * 转移时 batchAdd 会抄下转移前的负责人与领取时间写一条记录, 这两个值也正好在编辑前快照里,
     * 因此按它们定位就能精确命中这次转移写入的那条; 取最新一条是为了不误删同一负责人历史上更早的记录。
     *
     * @param customerId     客户ID
     * @param owner          转移前的负责人
     * @param collectionTime 转移前的领取时间
     */
    public void deleteTransferHistory(String customerId, String owner, Long collectionTime) {
        extCustomerOwnerMapper.deleteTransferHistory(customerId, owner, collectionTime);
    }

    public void deleteByCustomerIds(List<String> customerIds) {
        var wrapper = new LambdaQueryWrapper<CustomerOwner>();
        wrapper.in(CustomerOwner::getCustomerId, customerIds);
        customerOwnerMapper.deleteByLambda(wrapper);
    }
}
