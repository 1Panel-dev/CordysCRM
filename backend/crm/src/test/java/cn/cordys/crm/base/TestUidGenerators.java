package cn.cordys.crm.base;

import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.uid.impl.DefaultUidGenerator;
import cn.cordys.common.uid.worker.WorkerIdAssigner;
import cn.cordys.common.util.CommonBeanFactory;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import static org.mockito.Mockito.mockStatic;

/**
 * 单测使用独立的 ID 生成器，避免依赖数据库分配工作节点。
 */
public final class TestUidGenerators {

    private TestUidGenerators() {
    }

    public static DefaultUidGenerator create() {
        DefaultUidGenerator generator = new DefaultUidGenerator();
        ReflectionTestUtils.setField(generator, "workerIdAssigner", (WorkerIdAssigner) () -> 1L);
        generator.init();
        return generator;
    }

    /**
     * IDGenerator 在类初始化时缓存生成器，须在首次模拟前准备好实例，避免其他测试读到空值。
     * 调用方在同一个 try-with-resources 中关闭两个静态模拟。
     */
    public static MockedStatic<IDGenerator> mockIds(MockedStatic<CommonBeanFactory> beans) {
        beans.when(() -> CommonBeanFactory.getBean(DefaultUidGenerator.class)).thenReturn(create());
        return mockStatic(IDGenerator.class);
    }
}
