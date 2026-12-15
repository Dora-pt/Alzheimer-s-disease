# @r4/components

客户端共享组件库 v1.0。以源码形式由 `apps/shell-tauri` 引用，公共导出只从 `src/index.ts` 暴露。

## 稳定接口

| 导出 | 关键输入 | 输出/事件 | 约束 |
|---|---|---|---|
| `MetadataTableForm` | `definition`、`v-model`、`isItemVisible?`、`repeatHeader?`、`showScorePlaceholder?` | `update:modelValue`；`#control` 插槽 | 负责元数据表格/普通分节版式，不负责业务校验、请求和计分 |
| `CardViewer` | `label` | 展示图卡占位内容 | 正式图卡必须由受控本地目录加载，不进仓库 |
| `Timer20s` | `durationSec` | `update:modelValue` | 页面不得自行复制计时状态机 |
| `FontSizeSwitch` | `v-model` | `normal` / `large` | 只控制展示字号，不修改量表定义 |

`MetadataTableForm` 的 `#control` 插槽参数固定为：

```ts
{
  item: ScaleItem
  value: unknown
  update: (value: unknown) => void
}
```

示例：

```vue
<MetadataTableForm v-model="answers" :definition="definition" :is-item-visible="isVisible">
  <template #control="{ item, value, update }">
    <ItemControl :item="item" :model-value="value" @update:model-value="update" />
  </template>
</MetadataTableForm>
```

## 版本规则

- v1.x 内不删除导出、不改变现有 prop/事件语义；新增可选 prop 属兼容变更。
- 破坏性变更升主版本，并在 PR 中说明 ADR、调用方和迁移方式。
- 组件不直接访问 API、Pinia、Tauri `invoke` 或浏览器存储；原生能力由应用层 service/composable 封装。
- 量表字段与类型只引用 `@r4/renderer`，不另建同义模型。
