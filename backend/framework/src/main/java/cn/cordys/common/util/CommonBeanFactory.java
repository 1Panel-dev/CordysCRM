package cn.cordys.common.util;

import jakarta.servlet.Filter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.RegexPatternTypeFilter;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * 通用的Spring Bean工厂，用于从Spring容器中获取Bean并调用方法。
 * 实现了ApplicationContextAware接口，以便在需要时获取Spring的应用上下文。
 */
@Component
@Slf4j
public class CommonBeanFactory implements ApplicationContextAware {

    public static String BASE_X_P = "cn.cordys.xpack";
    // 保存ApplicationContext实例
    private static ApplicationContext context;

    /**
     * 根据Bean名称获取Bean实例
     *
     * @param beanName Bean的名称
     * @return 返回Bean实例，若未找到则返回null
     */
    public static Object getBean(String beanName) {
        try {
            // 如果上下文或Bean名称为空，则返回null
            if (context != null && StringUtils.isNotBlank(beanName)) {
                return context.getBean(beanName);
            }
        } catch (BeansException e) {
            // 捕获Spring的异常并返回null
            return null;
        }
        return null;
    }

    /**
     * 根据Bean类型获取Bean实例
     *
     * @param <T>       返回的Bean类型
     * @param className Bean的类型
     * @return 返回Bean实例，若未找到则返回null
     */
    public static <T> T getBean(Class<T> className) {
        try {
            // 如果上下文或类型为空，则返回null
            if (context != null && className != null) {
                return context.getBean(className);
            }
        } catch (BeansException e) {
            // 捕获Spring的异常并返回null
            return null;
        }
        return null;
    }

    /**
     * 获取指定类型的所有Bean实例
     *
     * @param <T>       返回的Bean类型
     * @param className Bean的类型
     * @return 返回所有类型为className的Bean实例的Map
     */
    public static <T> Map<String, T> getBeansOfType(Class<T> className) {
        return context.getBeansOfType(className);
    }

    /**
     * 调用指定Bean的方法
     *
     * @param beanName       Bean的名称
     * @param methodFunction 方法选择器函数，接受Bean的类类型并返回一个Method对象
     * @param args           方法调用的参数
     * @return 返回方法的执行结果，若发生异常则返回null
     */
    public static Object invoke(String beanName, Function<Class<?>, Method> methodFunction, Object... args) {
        try {
            Object bean = getBean(beanName);
            // 检查bean是否存在
            if (ObjectUtils.isNotEmpty(bean)) {
                Class<?> clazz = bean.getClass();
                // 使用提供的methodFunction来获取方法并执行
                Method method = methodFunction.apply(clazz);
                if (method != null) {
                    return method.invoke(bean, args);
                }
            }
        } catch (Exception e) {
            // 记录错误日志
            log.error(e.getMessage(), e);
        }
        return null;
    }

    public static boolean packageExists(String basePackage) {
        // 不使用默认的候选者过滤器（不只扫描 @Component）
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);

        // 添加一个总是匹配的过滤器：只要有类就算命中
        scanner.addIncludeFilter(new RegexPatternTypeFilter(Pattern.compile(".*")));

        // 按包路径扫描
        Set<BeanDefinition> defs = scanner.findCandidateComponents(basePackage);
        return !defs.isEmpty();
    }

    public static boolean packageExists() {
        return packageExists(BASE_X_P);
    }

    public static Filter getFilter() {
        try {
            if (!packageExists()) {
                return null;
            }
            final Class<? extends Filter> clazz = Class.forName(BASE_X_P + ".crm.ApiKeyPreFilter")
                    .asSubclass(Filter.class);
            return clazz.getDeclaredConstructor().newInstance();
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * 只调用扩展的双参数验签方法。旧版扩展的请求重载可能跳过验签，不能用作回退。
     *
     * @param accessKey 调用方的访问密钥
     * @param signature 待验证的签名
     * @return 验签通过的密钥所有者 ID，扩展不可用或验证失败时返回 null
     */
    public static String verifyApiKey(String accessKey, String signature) {
        if (StringUtils.isAnyBlank(accessKey, signature) || !packageExists()) {
            return null;
        }
        Object service = getBean("extLicenseService");
        if (service == null) {
            return null;
        }
        try {
            Method verify = service.getClass().getMethod("getUser", String.class, String.class);
            Object result = verify.invoke(service, accessKey, signature);
            return result instanceof String userId ? userId : null;
        } catch (ReflectiveOperationException e) {
            // 验签异常可能含凭据，拒绝认证且不记录原始异常。
            return null;
        }
    }

    /**
     * 调用指定类的静态方法，丢弃返回值；反射调用失败时忽略异常。
     *
     * @param className      类的全名，例如 "com.example.MyClass"
     * @param methodName     方法名
     * @param parameterTypes 方法参数类型
     * @param args           方法参数
     */
    public static void invokeStatic(String className, String methodName, Class<?>[] parameterTypes, Object... args) {
        try {
            // 1. 加载类
            Class<?> clazz = Class.forName(className);

            // 2. 获取方法
            Method method = clazz.getMethod(methodName, parameterTypes);

            // 3. 调用静态方法，第一个参数传 null
            method.invoke(null, args);
        } catch (Exception ignored) {
        }
    }

    /**
     * 设置ApplicationContext，Spring容器会自动注入上下文。
     *
     * @param ctx 当前的Spring应用上下文
     * @throws BeansException 如果出现错误
     */
    public void setApplicationContext(ApplicationContext ctx) throws BeansException {
        context = ctx;
    }

}
