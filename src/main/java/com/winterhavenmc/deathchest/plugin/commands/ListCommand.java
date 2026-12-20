/*
 * Copyright (c) 2022 Tim Savage.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://gnu.org>.
 *
 */

package com.winterhavenmc.deathchest.plugin.commands;

import com.winterhavenmc.deathchest.plugin.PluginMain;
import com.winterhavenmc.deathchest.plugin.messages.MessageId;
import com.winterhavenmc.deathchest.plugin.models.deathchest.ValidDeathChest;
import com.winterhavenmc.deathchest.plugin.sounds.SoundId;

import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.function.Predicate;

import javax.annotation.Nonnull;


/**
 * Class that implements the list subcommand. Displays a list of deployed death chests.
 */
final class ListCommand extends SubcommandAbstract
{
	private final Predicate<List<String>> OVER_MAX_ARGS = stringList -> stringList.size() > this.maxArgs;
	private final PluginMain plugin;


	ListCommand(final PluginMain plugin)
	{
		this.plugin = Objects.requireNonNull(plugin);
		this.name = "list";
		this.usageString = "/deathchest list [page]";
		this.description = MessageId.COMMAND_HELP_LIST;
		this.maxArgs = 2;
	}


	@Override
	public void displayUsage(final CommandSender sender)
	{
		if (sender.hasPermission("deathchest.list.other"))
		{
			sender.sendMessage("/deathchest list [username] [page]");
		}
		else
		{
			sender.sendMessage(getUsage());
		}
	}


	@Override
	public List<String> onTabComplete(final @Nonnull CommandSender sender,
									  final @Nonnull Command command,
									  final @Nonnull String alias,
									  final String[] args)
	{
		final List<String> returnList = new LinkedList<>();

		if (args.length == 2)
		{
			if (sender.hasPermission("deathchest.list.other"))
			{
				Map<UUID, String> chestOwners = new HashMap<>();
				for (ValidDeathChest validDeathChest : plugin.chestManager.getAllChests())
				{
					chestOwners.put(validDeathChest.ownerUid(),
							plugin.getServer().getOfflinePlayer(validDeathChest.ownerUid()).getName());
				}
				returnList.addAll(chestOwners.values());
			}
		}

		return returnList;
	}

	@Override
	public boolean onCommand(final CommandSender sender, final List<String> args)
	{
		if (!sender.hasPermission("deathchest.list"))
		{
			sendListMessage(sender, MessageId.COMMAND_FAIL_LIST_PERMISSION, Map.of());
			plugin.soundConfig.playSound(sender, SoundId.COMMAND_FAIL);
			return true;
		}

		if (OVER_MAX_ARGS.test(args))
		{
			sendListMessage(sender, MessageId.COMMAND_FAIL_ARGS_COUNT_OVER, Map.of());
			displayUsage(sender);
			plugin.soundConfig.playSound(sender, SoundId.COMMAND_FAIL);
			return true;
		}

		String passedPlayerName = getNameFromArgs(args);
		List<ValidDeathChest> displayRecords = new ArrayList<>();
		boolean displayNames = true;

		if (passedPlayerName.isEmpty())
		{
			if (sender instanceof Player player)
			{
				displayRecords = getChestsForPlayer(player);
				displayNames = false;
			}
			else
			{
				displayRecords = new ArrayList<>(plugin.chestManager.getAllChests());
			}
		}
		else
		{
			if (sender.hasPermission("deathchest.list.other"))
			{
				if (passedPlayerName.equals("*"))
				{
					displayRecords = new ArrayList<>(plugin.chestManager.getAllChests());
				}
				else
				{
					for (ValidDeathChest validDeathChest : plugin.chestManager.getAllChests())
					{
						if (validDeathChest.ownerName().toLowerCase().startsWith(passedPlayerName.toLowerCase()))
						{
							displayRecords.add(validDeathChest);
						}
					}
				}
			}
			else
			{
				sendListMessage(sender, MessageId.COMMAND_FAIL_LIST_OTHER_PERMISSION, Map.of());
				plugin.soundConfig.playSound(sender, SoundId.COMMAND_FAIL);
				return true;
			}
		}

		return displayChestList(sender, args, displayRecords, displayNames);
	}


	@SuppressWarnings("SameReturnValue")
	private boolean displayChestList(final CommandSender sender,
									 final List<String> args,
									 final List<ValidDeathChest> displayRecords,
									 final boolean displayNames)
	{
		if (displayRecords.isEmpty())
		{
			sendListMessage(sender, MessageId.LIST_EMPTY, Map.of());
			return true;
		}

		List<ValidDeathChest> sortableChests = new ArrayList<>(displayRecords);
		sortableChests.sort(Comparator.comparing(ValidDeathChest::expirationTime));

		int itemsPerPage = Math.max(1, plugin.getConfig().getInt("list-page-size-player", 5));
		if (sender instanceof ConsoleCommandSender)
		{
			itemsPerPage = Math.max(1, plugin.getConfig().getInt("list-page-size-console", 10));
		}

		int page = getPageFromArgs(args);
		int pageCount = ((sortableChests.size() - 1) / itemsPerPage) + 1;
		if (page > pageCount)
		{
			page = pageCount;
		}
		int startIndex = ((page - 1) * itemsPerPage);
		int endIndex = Math.min((page * itemsPerPage), sortableChests.size());

		List<ValidDeathChest> displayRange = sortableChests.subList(startIndex, endIndex);
		int listCount = startIndex;

		sendListMessage(sender, MessageId.LIST_HEADER, Map.of(
				"%PAGE_NUMBER%", String.valueOf(page),
				"%PAGE_TOTAL%", String.valueOf(pageCount),
				"%PAGE_COUNT%", String.valueOf(pageCount)
		));

		for (ValidDeathChest deathChest : displayRange)
		{
			listCount++;

			final Location loc = deathChest.getLocation();
			final String worldName = (loc != null && loc.getWorld() != null)
					? loc.getWorld().getName()
					: deathChest.worldName();
			final String locFormatted = (loc != null)
					? worldName + " [" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + "]"
					: worldName;

			final String expFormatted = formatRemainingTime(deathChest.expirationTime());
			final Instant protEnd = (plugin.getConfig().getInt("chest-protection-time", -1) < 0)
					? deathChest.expirationTime()
					: deathChest.protectionTime();
			final String protFormatted = formatRemainingTime(protEnd);


			final Map<String, String> macros = new HashMap<>();
			macros.put("%ITEM_NUMBER%", String.valueOf(listCount));
			macros.put("%OWNER%", deathChest.ownerName() != null ? deathChest.ownerName() : "Unknown");
			macros.put("%LOCATION%", locFormatted);
			macros.put("%WORLD%", worldName != null ? worldName : "world");
			macros.put("%EXPIRATION_DURATION%", expFormatted);
			macros.put("%PROTECTION_DURATION%", protFormatted);
			macros.put("%PROTECTION_DURATION_MINUTES%", protFormatted);

			if (displayNames)
			{
				sendListMessage(sender, MessageId.LIST_ITEM_ALL, macros);
			}
			else
			{
				sendListMessage(sender, MessageId.LIST_ITEM, macros);
			}
		}

		sendListMessage(sender, MessageId.LIST_FOOTER, Map.of(
				"%PAGE_NUMBER%", String.valueOf(page),
				"%PAGE_TOTAL%", String.valueOf(pageCount),
				"%PAGE_COUNT%", String.valueOf(pageCount)
		));
		return true;
	}

	private List<ValidDeathChest> getChestsForPlayer(final Player player)
	{
		return plugin.chestManager.getAllChests().stream()
				.filter(chest -> chest.ownerUid().equals(player.getUniqueId()))
				.toList();
	}


	private String formatRemainingTime(final Instant targetEnd)
	{
		final String lang = plugin.getConfig().getString("language", "en-US");
		final File langFile = new File(plugin.getDataFolder(), "language/" + lang + ".yml");
		final YamlConfiguration yaml = langFile.exists()
				? YamlConfiguration.loadConfiguration(langFile)
				: new YamlConfiguration();

		final String tsPrefix = yaml.contains("TIME_STRINGS") ? "TIME_STRINGS." : "MESSAGES.TIME_STRINGS.";

		if (targetEnd == null || !targetEnd.isAfter(Instant.EPOCH))
		{
			return yaml.getString(tsPrefix + "UNLIMITED", "бесконечно");
		}
		final long remainingMillis = Duration.between(Instant.now(), targetEnd).toMillis();
		if (remainingMillis <= 0)
		{
			return yaml.getString(tsPrefix + "LESS_THAN_ONE", "меньше минуты");
		}
		final long totalMinutes = Math.max(1L, (remainingMillis + 59_999L) / 60_000L);
		if (totalMinutes >= 1440 && totalMinutes % 1440 == 0)
		{
			long days = totalMinutes / 1440;
			return days + " " + yaml.getString(tsPrefix + (days == 1 ? "DAY" : "DAY_PLURAL"), "дн.");
		}
		if (totalMinutes >= 60 && totalMinutes % 60 == 0)
		{
			long hours = totalMinutes / 60;
			return hours + " " + yaml.getString(tsPrefix + (hours == 1 ? "HOUR" : "HOUR_PLURAL"), "ч.");
		}
		return totalMinutes + " " + yaml.getString(tsPrefix + (totalMinutes == 1 ? "MINUTE" : "MINUTE_PLURAL"), "мин.");
	}


	@SuppressWarnings("deprecation")
	private void sendListMessage(final CommandSender sender, final MessageId messageId, final Map<String, String> macros)
	{
		final String lang = plugin.getConfig().getString("language", "en-US");
		final File langFile = new File(plugin.getDataFolder(), "language/" + lang + ".yml");
		if (!langFile.exists())
		{
			sender.sendMessage(ChatColor.RED + "[DeathChest] Language file not found: " + langFile.getName());
			return;
		}
		final YamlConfiguration yaml = YamlConfiguration.loadConfiguration(langFile);
		final String key = messageId.name();
		final String base = yaml.contains("MESSAGES." + key) ? "MESSAGES." + key : key;

		if (!yaml.contains(base) || !yaml.getBoolean(base + ".enabled", true))
		{
			return;
		}
		String text = yaml.getString(base + ".string");
		if (text == null || text.isEmpty())
		{
			return;
		}
		for (Map.Entry<String, String> entry : macros.entrySet())
		{
			text = text.replace(entry.getKey(), entry.getValue());
		}
		sender.sendMessage(ChatColor.translateAlternateColorCodes('&', text));
	}



	private String getNameFromArgs(final List<String> args)
	{
		if (!args.isEmpty())
		{
			if (!isNumeric(args.getFirst()))
			{
				return args.getFirst();
			}
		}
		return "";
	}


	private int getPageFromArgs(final List<String> args)
	{
		int returnInt = 1;

		if (args.size() == 1 && isNumeric(args.getFirst()))
		{
			try
			{
				returnInt = Integer.parseInt(args.getFirst());
			}
			catch (NumberFormatException nfe)
			{
				// not a number
			}
		}
		else if (args.size() == 2 && isNumeric(args.get(1)))
		{
			try
			{
				returnInt = Integer.parseInt(args.get(1));
			}
			catch (NumberFormatException nfe)
			{
				// not a number
			}
		}
		return Math.max(1, returnInt);
	}


	private boolean isNumeric(final String strNum)
	{
		if (strNum == null || strNum.isEmpty())
		{
			return false;
		}
		for (int i = 0; i < strNum.length(); i++)
		{
			if (!Character.isDigit(strNum.charAt(i)))
			{
				return false;
			}
		}
		return true;
	}

}
