# Журнал реализации

## 00.01 · Репозиторий

Wrapper 8.8 проверил SHA-256 дистрибутива. Temurin 17.0.17 ARM64, gradlew help и побайтовое сравнение Master Plan прошли. MDK 47.4.28 получен с maven.minecraftforge.net, SHA-1 eee9145e892bb5ca5fe72323bd81c8522c53417f. Публикация отключена.

## 00.02 · Запуск Forge

ForgeGradle 6.0.54 и Forge 47.4.28 закреплены, Mojang official 1.20.1.
Проверены clean build, запуск reobfJar в чистом локальном экземпляре Forge с отдельным миром, save-all flush и stop. Для серверов использована копия уже настроенного eula.txt стенда 1.20.1. Клиентские проверки вынесены в src/smoke. Временное значение All Rights Reserved в метаданных не предоставляет лицензии на распространение. Решение о лицензии оставлено автору.
gradlew -Psmoke smokeClasses runServer runClient прошёл. Проверены события старта и остановки и инициализация TitleScreen на M4, без прохождения одиночной игры.

## 00.03 · JUnit 5 и Forge GameTest

Проверены отказ при инверсии JUnit-условия и ошибка GameTest при неверном Y пола. После исправления координаты шаблона tools/check прошёл, 1 JUnit и 1 GameTest. В CI подготовлены те же команды, на GitHub не выполнялись. JUnit Jupiter 5.12.2 (EPL-2.0, Maven Central) доступен только тестам. Мод и примеры Forge используют MDK с LGPL-2.1, отдельные игровые зависимости не добавлены.
