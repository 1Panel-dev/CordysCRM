package cn.cordys.file.engine;

import cn.cordys.common.util.CommonBeanFactory;
import org.apache.commons.lang3.Strings;

import static cn.cordys.file.engine.StorageType.S3;

/**
 * 按存储类型获取 S3 或本地文件仓库。
 */
public class FileCenter {

    // 私有构造函数，防止实例化
    private FileCenter() {
    }

    /**
     * 根据给定的存储类型返回对应的 {@link FileRepository} 实现。
     *
     * @param storage 存储类型名称，仅 {@code S3} 匹配 S3 仓库（区分大小写）。
     * @return S3 仓库，或在其他输入（包括 {@code null}）下返回本地仓库。
     */
    public static FileRepository getRepository(String storage) {
        if (Strings.CS.equals(S3.name(), storage)) {
            return CommonBeanFactory.getBean(S3Repository.class);
        } else {
            return CommonBeanFactory.getBean(LocalRepository.class);
        }
    }
}
