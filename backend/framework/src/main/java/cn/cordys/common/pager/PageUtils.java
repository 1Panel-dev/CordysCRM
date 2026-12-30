package cn.cordys.common.pager;

import cn.cordys.common.dto.FormOptionDTO;
import com.github.pagehelper.Page;

import java.util.List;
import java.util.Map;

/**
 * 分页工具类，提供分页信息设置功能。
 * <p>
 * 该类用于将 PageHelper 分页对象转换为自定义的分页对象 {@link Pager}。
 * </p>
 */
public class PageUtils {

    /**
     * 设置分页信息并返回自定义的分页对象。
     * <p>
     * 此方法将 PageHelper 的分页数据（如：当前页、每页记录数、总记录数）转换为自定义的 {@link Pager} 对象。
     * </p>
     *
     * @param <T>  数据列表的类型
     * @param page PageHelper 分页对象，包含分页相关的信息
     * @param list 分页查询结果数据列表
     * @return 包含分页信息的自定义分页对象 {@link Pager}
     * @throws RuntimeException 如果设置分页信息时发生错误，抛出运行时异常
     */
    public static <T> Pager<T> setPageInfo(Page<?> page, T list) {
        try {
            Pager<T> pager = new Pager<>();
            pager.setList(list);
            pager.setPageSize(page.getPageSize());
            pager.setCurrent(page.getPageNum());
            pager.setTotal(page.getTotal());
            return pager;
        } catch (Exception e) {
            throw new RuntimeException("保存当前页码数据时发生错误！", e);
        }
    }

    /**
     * 设置带有选项数据的分页信息
     *
     * @param <T>       数据列表的类型
     * @param page      分页对象
     * @param list      数据列表
     * @param optionMap 选项集合
     * @return 包含分页信息的自定义分页对象
     */
    public static <T> PagerWithOption<T> setPageInfoWithOption(Page<?> page, T list,
            Map<String, List<FormOptionDTO>> optionMap) {
        try {
            PagerWithOption<T> pager = new PagerWithOption<>();
            pager.setList(list);
            pager.setPageSize(page.getPageSize());
            pager.setCurrent(page.getPageNum());
            pager.setTotal(page.getTotal());
            pager.setOptionMap(optionMap);
            return pager;
        } catch (Exception e) {
            throw new RuntimeException("保存当前页码数据时发生错误！", e);
        }
    }

    /**
     * 设置带有评论数量的分页信息
     *
     * @param <T>          数据列表的类型
     * @param page         分页对象
     * @param list         数据列表
     * @param commentCount 评论数量
     * @return 包含分页信息的自定义分页对象
     */
    public static <T> PagerWithCommentCount<T> setPageInfoWithCommentCount(Page<?> page, T list, long commentCount) {
        try {
            PagerWithCommentCount<T> pager = new PagerWithCommentCount<>();
            pager.setList(list);
            pager.setPageSize(page.getPageSize());
            pager.setCurrent(page.getPageNum());
            pager.setTotal(page.getTotal());
            pager.setCommentCount(commentCount);
            return pager;
        } catch (Exception e) {
            throw new RuntimeException("保存当前页码数据时发生错误！", e);
        }
    }
}
