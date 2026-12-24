package cn.cordys.mybatis.lambda;

import java.lang.invoke.SerializedLambda;

/**
 * 从反射提取的 Lambda 元数据中读取实现方法名。
 */
public class ReflectLambdaMeta extends LambdaMeta {

    private final SerializedLambda lambda;

    /**
     * 构造函数，初始化 ReflectLambdaMeta 实例。
     *
     * @param lambda 被序列化的 Lambda 表达式
     */
    public ReflectLambdaMeta(SerializedLambda lambda) {
        this.lambda = lambda;
    }

    /**
     * 获取 Lambda 实现方法的名称，并转换为 snake_case 格式。
     *
     * @return Lambda 实现方法的名称（snake_case 格式）
     */
    @Override
    public String getImplMethodName() {
        return toSnakeCase(lambda.getImplMethodName());
    }
}
