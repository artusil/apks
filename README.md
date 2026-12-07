# Экспериментальный обход конфликта Sable / NeoVulkanMod

Для Minecraft 1.21.1, NeoForge и строго Sable 2.0.5 со встроенным Veil 4.3.2. Это **изменённая копия Sable**, не отдельный мод: она исключает одну оптимизацию Veil `PerformanceAbstractTextureMixin`, конфликтующую с заменой `AbstractTexture.setFilter` в NeoVulkanMod 0.5.5-dev+3.1. Это обход конкретной ошибки из лога, а не полная совместимость Veil и Vulkan. Дальнейшие ошибки, особенно связанные с OpenGL/рендером, возможны. Iris/Sodium-шейдеры патч не добавляет.

## Установка и проверка

1. Создайте резервную копию мира и исходной сборки.
2. Временно переместите **оригинальный** `sable-neoforge-1.21.1-2.0.5.jar` из папки `mods` (не оставляйте два Sable внутри).
3. Скопируйте в `mods` файл `release/sable-vulkan-experimental.jar`. VulkanMod и остальные моды оставьте как были.
4. Проверьте запуск; если игра упадёт, пришлите новый полный `latest.log` и crash report. Для отката удалите экспериментальный файл и верните исходный Sable.

Патч не проверен запуском Minecraft, увеличение FPS не гарантируется. В логе также есть несколько версий некоторых модов — при следующих ошибках стоит проверить дубликаты.

## Воспроизведение

Нужен Python 3.9+: `python tools/patch_sable.py sable-neoforge-1.21.1-2.0.5.jar release/sable-vulkan-v2-experimental.jar`. Программа не перезаписывает исходный файл и отказывается перезаписывать готовый результат. Актуальный скрипт удаляет две конфликтующие записи из JSON внутри вложенного Veil и не меняет байткод. Исходный Sable содержит собственные условия лицензирования, Veil — LGPLv3; лицензии сохранены в соответствующих архивах.

## Экспериментальный обход ошибки видимости NeoVulkanMod

В логе от 16:04:17 NeoVulkanMod 0.5.5-dev+3.1 падает на `LevelRendererMixin.setSectionDirty`: private `@Overwrite` не может заменить public метод. `release/vulkanmod-visibility-experimental.jar` — изменённая копия сохранённого NeoVulkanMod, **не отдельный мод**. В ней у одного метода `setSectionDirty(IIIZ)V` mixin-класса изменён флаг доступа с private на public; код метода не менялся. Что именно сделало целевой метод public в конкретной сборке, неизвестно.

1. Сделайте резервную копию сборки и миров. Тестируйте сначала на новом мире.
2. Уберите оригинальный `vulkanmod-0.5.5-dev+3.1.jar` из `mods` и поставьте вместо него `release/vulkanmod-visibility-experimental.jar`. Не ставьте обе копии одновременно. Forgified Fabric API и экспериментальный Sable оставьте.
3. Для отката удалите экспериментальный VulkanMod и верните оригинал. При следующем вылете сохраните полный `latest.log` и crash report.

Создание версии 2: `python tools/patch_vulkan.py 'vulkanmod-0.5.5-dev+3.1.jar' release/vulkanmod-visibility-v2-experimental.jar` (нужен Python 3.9+, файл результата не должен существовать). Скрипт проверяет SHA-256 оригинала и структуру класса. Версия 2 изменяет два class-файла, по одному байту в каждом. **Запуск Minecraft не проверен**; этот обход не гарантирует работу Vulkan, Sable/Veil, шейдеров или FPS. Возможны новые конфликты рендеринга и повреждение мира, поэтому резервная копия обязательна. Исходный NeoVulkanMod заявляет LGPL-3.0; оригинальный JAR и скрипт изменения сохранены рядом.

### Версия 2

Следующий лог сообщил аналогичную ошибку для `render.entity.LevelRendererM.renderEntity`. В `release/vulkanmod-visibility-v2-experimental.jar` также изменена видимость этого метода с private на public. Версия 2 включает оба изменения и **заменяет**, а не дополняет, предыдущий экспериментальный VulkanMod. Других изменений содержимого архива нет (по одному байту в каждом из двух class-файлов). Скрипт `tools/patch_vulkan.py` теперь создаёт версию 2 из оригинального JAR. Игра и работа рендеринга не проверялись; возможны дальнейшие ошибки.

## Экспериментальный локальный обход Create Aeronautics 1.3.2 / Vulkan

Лог с Vulkan v2 показывает конфликт `aeronautics.mixins.json:render.vanilla.LevelRendererMixin` и замены `renderSectionLayer` в VulkanMod. `tools/patch_aeronautics.py` создаёт из пользовательского `create-aeronautics-bundled-1.21.1-1.3.2.jar` новый JAR, удалив эту единственную запись из конфигурации вложенного Aeronautics. Mixin содержит логику рендера Levitite: её отключение может нарушить эффекты и не обеспечивает полноценную совместимость. Файл мода содержит ресурсы All Rights Reserved; учитывайте условия правообладателя при дальнейшем распространении.

Установите Python 3.9 или новее, поместите скрипт и оригинальный Aeronautics 1.3.2 в одну папку вне mods, откройте в ней командную строку Windows и выполните:

```
py patch_aeronautics.py create-aeronautics-bundled-1.21.1-1.3.2.jar aeronautics-vulkan-experimental.jar
```

Если `py` не найден, установите Python или используйте `python` вместо `py`. Переместите обе оригинальные версии Aeronautics из `mods` и установите полученный файл вместо них. Верните оригинальные файлы для отката. Не удаляйте оригиналы: они нужны для восстановления. Сначала сделайте резервные копии миров, тестируйте на новом мире. Не меняйте одновременно Vulkan v2. Если запуск не удался, пришлите новый полный лог.

Структурная проверка проведена на сторонней копии версии 1.3.2: изменён только вложенный `aeronautics.mixins.json`, из списка client удалена одна запись. Происхождение копии не проверено по официальному хешу. Запуск Minecraft и совместимость рендеринга не проверены.

### Sable v2: дополнительный конфликт Veil

Для ошибки `veil.neoforge.mixins.json:client.debug.vanilla.DebugLevelRendererMixin` при конфликте с `renderSectionLayer` NeoVulkanMod создан `release/sable-vulkan-v2-experimental.jar`. Он сохраняет предыдущий обход `PerformanceAbstractTextureMixin` и дополнительно отключает `client.debug.vanilla.DebugLevelRendererMixin` внутри Veil. Это может повлиять на отладочный профайлинг; полная совместимость не обеспечена. Воспроизведение: `python tools/patch_sable.py sable-neoforge-1.21.1-2.0.5.jar release/sable-vulkan-v2-experimental.jar`. Установить строго вместо предыдущего экспериментального Sable, не вместе с ним или оригиналом. Архив и вложенный JAR проверены, игру не запускали; резервируйте миры и тестируйте на новом мире.

### Sable v3: конфликт perspective Veil

`release/sable-vulkan-v3-experimental.jar` дополнительно отключает `client.perspective.vanilla.LevelRendererMixin` из Veil из-за конфликта с VulkanMod на `setupRender`, сохраняя оба обхода v2. Функции Veil, связанные с отрисовкой дополнительных перспектив, и зависящие от них эффекты могут работать неправильно или не работать. Это не реализация совместимости рендереров. Архив проверен, игра не запускалась. Используйте только вместо предыдущей версии Sable; сделайте резервную копию миров и тестируйте на новом мире. Воспроизведение: `python tools/patch_sable.py sable-neoforge-1.21.1-2.0.5.jar release/sable-vulkan-v3-experimental.jar`.

### Эксперимент VulkanMod для отрисовки сущностей Sable

`release/vulkanmod-sable-entity-experimental.jar` — замена VulkanMod v2, предназначенная для ошибки `sable.mixins.json:entity.entity_rendering.LevelRendererMixin` против VulkanMod `renderEntity`. В ней отключён Vulkan mixin `render.entity.LevelRendererM` целиком: его группировка/оптимизация отрисовки существ и связанные обработчики больше не работают. Это сохраняет mixin Sable, но не доказывает их совместимость; возможны падение FPS, ошибки отрисовки или другие вылеты. Остальная логика VulkanMod, в том числе отсечение существ, не проверена совместно с этим изменением. Проверена структура архива, игра не запускалась. Используйте вместо, а не вместе с любой другой версией VulkanMod; Sable v3 оставить. Резервируйте миры и тестируйте на новом мире. Воспроизведение: `python tools/patch_vulkan_sable.py release/vulkanmod-visibility-v2-experimental.jar release/vulkanmod-sable-entity-experimental.jar`.

### Sable v4: экспериментальный обход конфликта отрисовки воды

`release/sable-vulkan-v4-experimental.jar` основан на v3 и дополнительно отключает `sublevel_render.impl.vanilla.water_occlusion.LevelRendererMixin` в Sable, конфликтующий с VulkanMod `renderSectionLayer`. Это только обход загрузки: вода может отображаться внутри лодок/движущихся конструкций или некорректно, другие ошибки и вылеты возможны. Архив проверен, игра и отображение воды не проверялись. Устанавливать вместо Sable v3, не рядом. Сделайте копию миров и тестируйте в новом мире. Воспроизведение: `python tools/patch_sable_water.py release/sable-vulkan-v3-experimental.jar release/sable-vulkan-v4-experimental.jar`.
