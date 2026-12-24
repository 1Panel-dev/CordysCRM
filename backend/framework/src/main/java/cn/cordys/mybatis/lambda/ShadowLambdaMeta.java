package cn.cordys.mybatis.lambda;

/**
 * 从反序列化得到的 {@link SerializedLambda} 中读取实现方法名。
 */
public class ShadowLambdaMeta extends LambdaMeta {
    private final SerializedLambda lambda;

    /**
     * 构造方法，接收一个 {@link SerializedLambda} 对象。
     *
     * @param lambda {@link SerializedLambda} 对象，包含 Lambda 表达式的序列化信息。
     */
    public ShadowLambdaMeta(SerializedLambda lambda) {
        this.lambda = lambda;
    }

    /**
     * 获取 Lambda 实现的方法名称，并将其转换为蛇形命名法（snake_case）。
     *
     * @return 转换后的方法名称。
     */
    @Override
    public String getImplMethodName() {
        return toSnakeCase(lambda.getImplMethodName());
    }
}
