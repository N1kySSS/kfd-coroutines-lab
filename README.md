# Гонка, которую ты докажешь

| Команда в PowerShell | Что запускается |
| --- | --- |
| `.\gradlew.bat build` | Сборка, последовательный пример для обеих версий индексатора и проверка запуска Lincheck. |
| `.\gradlew.bat :proof:raceProof -Pkfd.target=given` | Ваш конкурентный тест для исходной версии. |
| `.\gradlew.bat :proof:raceProof -Pkfd.target=fixed` | Тот же тест для исправленной версии. |

В Linux и macOS используйте `./gradlew` вместо `.\gradlew.bat`. Для первой сборки нужен доступ к репозиториям зависимостей. Обе версии индексатора в шаблоне одинаковы. Первоначальная сборка должна пройти. Специализированная проверка `raceProof` содержит заготовку для вашего сценария и при первом запуске остановится на ней.

## Отчёт

### 1. Дефект

Стартовый коммит: [ссылка на коммит](https://github.com/N1kySSS/kfd-coroutines-lab/commit/f420a1701a0d771787cc1aee93bad1945727e66a).

Исходник: [totalLines += lines](./given/src/main/kotlin/lab/given/Indexer.kt#L11).

`record()` меняет два поля: `totalLines` и `filesByExtension`. Карта защищена через `synchronized(filesByExtension)`, а `totalLines += lines` стоит вне замка. Это три отдельных действия: прочитать, прибавить, записать.

Пример: записи `A.kt` (3 строки) и `B.kt` (5 строк). Ожидается `totalLines = 8` и `filesByExtension = {kt=2}`.

Что может пойти не так на строке `Indexer.kt:11`:

1. Поток 2 (`B.kt`, 5) читает `totalLines` и получает 0, затем его переключают.
2. Поток 1 (`A.kt`, 3) читает 0, записывает 3 и проходит остальную часть `record()`.
3. Поток 2 продолжает со старым значением 0 и записывает 0 + 5 = 5. Тройка потеряна.

Итог: `totalLines = 5` вместо 8. Карта верна (`{kt=2}`), потому что она под замком.

Примечание: в `/given` и `/fixed` я добавил `implements IndexerRepository` (интерфейс в модуле `base`, туда же вынесен `Stats`), чтобы тесты могли работать с обеими версиями одинаково. Логика метода `record()` в `/given` осталась прежней, ошибка сохранена.

### 2. Исправление

Исправленный коммит: [ссылка на коммит](https://github.com/N1kySSS/kfd-coroutines-lab/commit/f420a1701a0d771787cc1aee93bad1945727e66a).

Изменённые строки: [fixed/changes](./fixed/src/main/kotlin/lab/fixed/Indexer.kt#L7-15).

Оба изменения общих данных (`totalLines` и `filesByExtension`) выполняются под одним замком `lock`. Вычисление расширения (`substringAfterLast`) не трогает общие данные, поэтому оно вне замка, и замок держится меньше.

Гарантия: пока один поток выполняет блок под замком, другой в него войти не может, поэтому цепочка «прочитать, прибавить, записать» не прерывается чужой записью. Чередование невозможно: поток 2 не может прочитать `totalLines`, пока поток 1 не закончил его обновлять. Выход из `synchronized` также делает изменения видимыми следующему потоку, который возьмёт тот же замок.

### 3. Проверки

Первая трасса (сокращённо):

```
java.lang.IllegalStateException: CUSTOM_CHECK: expected 8 {kt=2}, actual 5 {kt=2}

Thread 2: $indexer.record("B.kt", 5)
            totalLines ➜ 0              (Indexer.kt:11)
            switch
Thread 1: $indexer.record("A.kt", 3)
            totalLines ➜ 0              (Indexer.kt:11)
            totalLines = 3              (Indexer.kt:11)
            ... MONITORENTER / put("kt", 1) / MONITOREXIT
Thread 2:   totalLines = 5              (Indexer.kt:11)
            ... MONITORENTER / put("kt", 2) / MONITOREXIT
Main:     snapshot.getTotalLines(): 5
```

Полная трасса выводится в консоль при запуске `.\gradlew.bat :proof:raceProof '-Pkfd.target=given'`.

```
RACE-PROOF: 100/100 runs failed on given/
RACE-PROOF: 0/100 runs failed on fixed/
```

Ссылки на запуски: [ci](https://github.com/N1kySSS/kfd-coroutines-lab/actions/runs/46895660248), [race-proof](https://github.com/N1kySSS/kfd-coroutines-lab/actions/runs/46893821017).

Обычный тест `fixedMatchesSequential` сравнивает `fixed/` (8 потоков, 200 000 элементов, 5 расширений) с последовательным эталоном по сумме строк и по распределению файлов по расширениям.

### 4. Замеры

Условия: 12 доступных процессоров, Windows 11, JDK 25.0.4.1.

Вход: 200 000 элементов, SEED=42, построен один раз; генерация, проверки и печать вне замера. Единицы: миллисекунды. Прогрев: 3 запуска каждого варианта; далее 5 измерений, варианты чередуются от раунда к раунду.

| Конфигурация | Измерения, мс | Медиана | Разброс (мин–макс) |
| --- | --- | --- | --- |
| `given/`, 8 потоков | 33 27 29 30 30 | 30 | 27–33 |
| `fixed/`, 8 потоков | 26 27 26 26 28 | 26 | 26–28 |
| `fixed/`, 1 поток | 9 9 9 10 9 | 9 | 9–10 |

Изменение времени: (26 − 30) / 30 × 100% ≈ −13,3%. В этой серии `fixed/` на 8 потоках оказался быстрее `given/`. Вывод : исправление не дало заметного замедления. Результат `given/` при этом неверный (теряются обновления), так что сравнивается время, а не равноценная работа.

Масштабирование `fixed/`: ускорения нет, на 8 потоках работа примерно в 2,9 раза медленнее, чем на одном.

Объяснение: работа на одну запись очень мала (разбор пути и два обновления), поэтому её суммарный объём (200 000 записей) мал по сравнению со стоимостью конкуренции. Все 8 потоков борются за один замок, и большую часть времени поток ждёт, а не считает. Один поток замок не ждёт, а ещё не тратит время на запуск потоков и работает с данными подряд. Восемь потоков не гарантируют восемь свободных ядер, а процессорное время делится с другими программами. Вдобавок значения измерены в целых миллисекундах и малы (9–33 мс), поэтому погрешность заметна.

# Импорт страниц через Flow («Как остановить и продолжить загрузку»)

Код: [PageClient.kt](./fixed/src/main/kotlin/lab/fixed/PageClient.kt) (клиент и холодный `fileFlow`),
[ImportRun.kt](./fixed/src/main/kotlin/lab/fixed/ImportRun.kt) (импорт, `progress`, продолжить и начать заново).
Тесты: [ImportTest.kt](./proof/src/test/kotlin/lab/proof/ImportTest.kt).

Коммит: [ссылка на коммит](https://github.com/N1kySSS/kfd-coroutines-lab/commit/d9f1942e01831e4ba2b134293ff6f965a51c0ca5).

### 1. Как запустить тесты

`.\gradlew.bat :proof:cleanTest :proof:test --tests "*.ImportTest" --info`

В Linux и macOS используйте `./gradlew` вместо `.\gradlew.bat`.

### 2. Обычный запуск (расширение `kt`, лимит 3)

```
ImportTest > ktLimit3() STANDARD_OUT
    Default start: requests=[1, 2], state=ImportProgress(status=DONE, files=3, lines=24, failedPage=null)
```

- Запрошены страницы 1 и 2. Страница 3 не нужна: три файла набрались на второй.
- Индексатор сохранил 3 файла и 24 строки (Main.kt 12 + Parser.kt 7 + Report.kt 5).
- Пользователь увидел статус «готово».

### 3. Прерванный запуск (Стоп во время ожидания страницы 2)

```
ImportTest > cancelWhileWaiting() STANDARD_OUT
    Cancelled start, before Stop: state=ImportProgress(status=RUNNING, files=1, lines=12, failedPage=null)
    Cancelled, after Stop: requests=[1, 2], state=ImportProgress(status=CANCELLED, files=1, lines=12, failedPage=null), isCancelled=true
```

- Запрошены страницы 1 и 2. До страницы 3 дело не дошло.
- Индексатор сохранил 1 файл и 12 строк (Main.kt). Файлы второй страницы не учтены.
- Пока страница 2 ждала ответа, пользователь видел «в работе, 1 файл, 12 строк». После Стоп видит «отменено» с теми же числами, а у корутины `isCancelled == true`.

### 4. Проверка сборки

Workflow `ci` на последнем коммите: [запуск ci](https://github.com/N1kySSS/kfd-coroutines-lab/actions/runs/46973044159).
