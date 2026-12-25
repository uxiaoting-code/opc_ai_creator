package com.opc.server.init;

import com.opc.server.entity.MarketOrder;
import com.opc.server.entity.enums.MarketOrderStatus;
import com.opc.server.entity.enums.MediaType;
import com.opc.server.repository.MarketOrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/** 接单市场演示数据（M1）。 */
@Component
@Order(8)
@ConditionalOnProperty(prefix = "opc.seed", name = "enabled", havingValue = "true", matchIfMissing = true)
public class MarketOrderSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(MarketOrderSeeder.class);

    private final MarketOrderRepository marketOrderRepository;

    public MarketOrderSeeder(MarketOrderRepository marketOrderRepository) {
        this.marketOrderRepository = marketOrderRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        LocalDateTime now = LocalDateTime.now();
        List<MarketOrder> orders = List.of(
                order("MO202610290001", "春季香水商品主图套组", "花漾美妆",
                        "为一款春季香水制作 4 张商品主图，要求高级、干净、有自然光感。",
                        MediaType.IMAGE, 6800L, 12, now.plusHours(26), 20, 12,
                        List.of("1:1 方图", "纯白或奶油背景", "保留瓶身真实质感", "提交 PNG")),
                order("MO202610290002", "咖啡机 15 秒展示视频", "森屿家电",
                        "生成一段咖啡机旋转展示视频，带蒸汽和生活化场景，适合抖音竖屏。",
                        MediaType.VIDEO, 12800L, 48, now.plusHours(18), 10, 7,
                        List.of("9:16 竖屏", "15 秒左右", "镜头平稳", "包含产品正面")),
                order("MO202610290003", "跨境耳机英文口播", "GlobalTrade",
                        "根据商品卖点生成 30 秒英文口播音频，语气自然、适合电商详情页。",
                        MediaType.AUDIO, 8800L, 8, now.plusDays(2), 30, 18,
                        List.of("美式英语", "约 30 秒", "语速适中", "无背景音乐")),
                order("MO202610290004", "女装数字人讲解视频", "MUSE 女装",
                        "使用数字人口播展示新品卖点，画风亲和，适合直播间预热。",
                        MediaType.VIDEO, 15800L, 48, now.plusHours(34), 15, 9,
                        List.of("9:16 竖屏", "女性数字人", "口型自然", "时长 45 秒")),
                order("MO202610290005", "护肤详情页长图", "溪野实验室",
                        "生成一张适合详情页的商品长图，包含产品、成分和核心卖点。",
                        MediaType.IMAGE, 7800L, 12, now.plusDays(3), 25, 10,
                        List.of("3:4 比例", "清爽绿色调", "留出文字区域", "提交 JPG")),
                order("MO202610290006", "食品礼盒多语言配音", "东瀛优品",
                        "生成日语和中文两版礼盒介绍音频，语气温柔，适合短视频。",
                        MediaType.AUDIO, 5600L, 8, now.plusDays(4), 30, 10,
                        List.of("中日双语", "女声", "30 秒内", "可下载 MP3")),
                order("MO202611050001", "夏日女装模特上身图", "MUSE 女装",
                        "生成 4 张夏季女装模特上身图，突出面料垂感和自然光氛围。",
                        MediaType.IMAGE, 8800L, 12, now.plusHours(40), 30, 8,
                        List.of("3:4 比例", "模特上身", "自然光", "提交 JPG")),
                order("MO202611050002", "家居香薰短视频", "森屿家居",
                        "生成一段 15 秒香薰产品氛围视频，镜头缓慢推进，突出烟雾和暖光。",
                        MediaType.VIDEO, 13800L, 48, now.plusHours(30), 20, 5,
                        List.of("9:16 竖屏", "15 秒左右", "镜头平稳", "暖色氛围")),
                order("MO202611050003", "咖啡礼盒中文男声口播", "山野咖啡",
                        "生成一段中文男声商品口播，介绍礼盒卖点和节日送礼场景。",
                        MediaType.AUDIO, 7200L, 8, now.plusDays(3), 25, 6,
                        List.of("中文男声", "约 30 秒", "语气沉稳", "可下载 MP3")),

                order("MO202612250001", "秋季针织开衫模特上身图", "MUSE 女装",
                        "生成 4 张秋季针织开衫模特上身图，突出柔软面料、宽松版型和温柔自然光氛围。",
                        MediaType.IMAGE, 8800L, 12, now.plusHours(24), 30, 0,
                        List.of("3:4 竖版", "模特上身", "突出针织纹理与垂坠感", "自然光，提交 JPG")),

                order("MO202612250002", "法式碎花连衣裙电商主图", "Lune 女装",
                        "制作 4 张法式碎花连衣裙商品主图，突出收腰剪裁、轻盈雪纺和干净的独立站视觉。",
                        MediaType.IMAGE, 9200L, 12, now.plusHours(36), 25, 0,
                        List.of("1:1 方图", "奶油色简洁背景", "模特自然站姿", "突出裙摆与面料纹理，提交 PNG")),

                order("MO202612250003", "通勤西装两件套详情页海报", "MUSE Studio",
                        "制作一张适合女装详情页的通勤西装两件套视觉海报，体现利落剪裁和高级面料质感。",
                        MediaType.IMAGE, 7800L, 12, now.plusHours(40), 25, 0,
                        List.of("3:4 竖版", "极简灰白背景", "突出西装肩线与面料纹理", "预留标题区域，提交 JPG")),

                order("MO202612250004", "夏季雪纺连衣裙 10 秒展示视频", "MUSE 女装",
                        "用模特上身图生成一段 10 秒竖屏视频，模特缓慢转身，裙摆随动作自然飘动。",
                        MediaType.VIDEO, 14800L, 48, now.plusHours(30), 15, 0,
                        List.of("9:16 竖屏", "约 10 秒", "镜头平稳", "裙摆动态自然，人物外观保持一致")),

                order("MO202612250005", "户外冲锋衣模特转场视频", "NorthTrail",
                        "生成一段 15 秒女款冲锋衣展示视频，从室内试穿自然转场到户外，突出防风和防水细节。",
                        MediaType.VIDEO, 16800L, 48, now.plusHours(48), 12, 0,
                        List.of("9:16 竖屏", "约 15 秒", "室内到户外转场", "展示全身与袖口面料细节")),

                order("MO202612250006", "女装新品英文卖点口播", "MUSE Global",
                        "生成一段英文女装新品口播，介绍秋季连衣裙的剪裁、面料垂感和日常通勤搭配场景。",
                        MediaType.AUDIO, 8600L, 8, now.plusDays(3), 30, 0,
                        List.of("美式英语", "20～30 秒", "语气自然有亲和力", "无背景音乐，可下载 MP3"))
        );

        int inserted = 0;
        int refreshed = 0;
        for (MarketOrder order : orders) {
            var existing = marketOrderRepository.findByOrderNo(order.getOrderNo());
            if (existing.isEmpty()) {
                marketOrderRepository.save(order);
                inserted++;
                continue;
            }

            MarketOrder persisted = existing.get();
            if (persisted.getDeadlineAt() == null || !persisted.getDeadlineAt().isAfter(now)) {
                persisted.setDeadlineAt(order.getDeadlineAt());
                marketOrderRepository.save(persisted);
                refreshed++;
            }
        }
        log.info("接单市场初始化完成：新增 {} 条，刷新过期演示订单 {} 条", inserted, refreshed);
    }

    private MarketOrder order(String orderNo,
                              String title,
                              String brandName,
                              String description,
                              MediaType mediaType,
                              Long rewardFen,
                              int creditCost,
                              LocalDateTime deadlineAt,
                              int tasksTotal,
                              int tasksTaken,
                              List<String> requirements) {
        return MarketOrder.builder()
                .orderNo(orderNo)
                .title(title)
                .brandName(brandName)
                .description(description)
                .mediaType(mediaType)
                .rewardFen(rewardFen)
                .creditCost(creditCost)
                .deadlineAt(deadlineAt)
                .tasksTotal(tasksTotal)
                .tasksTaken(tasksTaken)
                .requirements(requirements)
                .status(MarketOrderStatus.OPEN)
                .build();
    }
}
