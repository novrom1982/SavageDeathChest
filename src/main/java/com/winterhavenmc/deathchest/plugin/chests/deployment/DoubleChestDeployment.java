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
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 *
 */

package com.winterhavenmc.deathchest.plugin.chests.deployment;

import com.winterhavenmc.deathchest.plugin.PluginMain;
import com.winterhavenmc.deathchest.plugin.chests.*;
import com.winterhavenmc.deathchest.plugin.chests.search.QuadrantSearch;
import com.winterhavenmc.deathchest.plugin.chests.search.SearchResult;
import com.winterhavenmc.deathchest.plugin.chests.search.SearchResultCode;

import com.winterhavenmc.deathchest.plugin.models.deathchest.DeathChest;
import com.winterhavenmc.deathchest.plugin.models.deathchest.ValidDeathChest;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.data.type.Chest;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collection;


public class DoubleChestDeployment extends AbstractDeployment implements Deployment
{
	/**
	 * Class constructor
	 *
	 * @param plugin reference to plugin main class
	 * @param player the player for whom a death chest is being deployed
	 * @param droppedItems the player's death drops
	 */
	public DoubleChestDeployment(final PluginMain plugin, final Player player, final Collection<ItemStack> droppedItems)
	{
		super(plugin, player, droppedItems);
	}

	public DoubleChestDeployment(final PluginMain plugin, final Player player, final Collection<ItemStack> droppedItems, final Location originLocation, Player killer)
	{
		super(plugin, player, droppedItems, originLocation, killer);
	}


	/**
	 * Execute the deployment of death chest
	 *
	 * @return the result of the attempted death chest deployment
	 */
	@Override
	public SearchResult deploy()
	{
		// make copy of dropped items
		Collection<ItemStack> remainingItems = new ArrayList<>(droppedItems);

		// search for valid chest location
		SearchResult searchResult = new QuadrantSearch(plugin, player, ChestSize.DOUBLE, originLocation).execute();

		// if only single chest location found, deploy single chest
		if (searchResult.getResultCode().equals(SearchResultCode.PARTIAL_SUCCESS))
		{
			searchResult = new SingleChestDeployment(plugin, player, remainingItems, originLocation, killer).deploy();

			// if single chest deployment was successful, set PARTIAL_SUCCESS result
			if (searchResult.getResultCode().equals(SearchResultCode.SUCCESS))
			{
				searchResult.setResultCode(SearchResultCode.PARTIAL_SUCCESS);
			}

			// return result
			return searchResult;
		}

		// if search failed, finalize deployment to drop items and send message
		if (!searchResult.getResultCode().equals(SearchResultCode.SUCCESS))
		{
			searchResult.setRemainingItems(remainingItems);
			final Location fallbackLocation = (searchResult.getLocation() != null) ? searchResult.getLocation() : originLocation;
			DeathChest deathChest = DeathChest.of(player, killer, fallbackLocation, plugin.getConfig());
			if (deathChest instanceof ValidDeathChest validDeathChest)
			{
				this.finalize(searchResult, validDeathChest);
			}
			else
			{
				for (ItemStack item : remainingItems)
				{
					if (fallbackLocation != null && fallbackLocation.getWorld() != null)
					{
						fallbackLocation.getWorld().dropItemNaturally(fallbackLocation, item);
					}
				}
			}

			return searchResult;
		}

		// if require-chest option is enabled
		// and player does not have permission override
		if (chestRequired())
		{
			// check that player has chest in inventory
			if (containsChest(remainingItems))
			{
				// if consume-required-chest configured true: remove one chest from remaining items
				if (plugin.getConfig().getBoolean("consume-required-chest")) {
					remainingItems = removeOneChest(remainingItems);
				}
			}
			// else return NO_CHEST result
			else
			{
				searchResult.setResultCode(SearchResultCode.NO_REQUIRED_CHEST);
				searchResult.setRemainingItems(remainingItems);
				DeathChest deathChest = DeathChest.of(player, killer, searchResult.getLocation(), plugin.getConfig());
				if (deathChest instanceof ValidDeathChest validDeathChest)
				{
					this.finalize(searchResult, validDeathChest);
				}
				return searchResult;
			}
		}

		// create new deathChest object for player
		DeathChest deathChest = DeathChest.of(player, killer, searchResult.getLocation(), plugin.getConfig());

		if (deathChest instanceof ValidDeathChest validDeathChest)
		{
			// place chest at result location
			placeChest(validDeathChest, searchResult.getLocation(), ChestBlockType.RIGHT_CHEST);

			// place sign on chest
			new ChestSign(plugin, player, validDeathChest).place();

			// attempt to place second chest

			// if require-chest option is enabled
			// and player does not have permission override
			if (plugin.getConfig().getBoolean("require-chest")
					&& !player.hasPermission("deathchest.freechest"))
			{
				// check that player has chest in inventory
				if (containsChest(remainingItems))
				{
					// if consume-required-chest configured true: remove one chest from remaining items
					if (plugin.getConfig().getBoolean("consume-required-chest"))
					{
						remainingItems = removeOneChest(remainingItems);
					}
				}
				// else return new PARTIAL_SUCCESS result with location and remaining items after filling chest
				else
				{
					searchResult.setResultCode(SearchResultCode.PARTIAL_SUCCESS);
					searchResult.setRemainingItems(plugin.chestManager.fill(remainingItems, validDeathChest));
					this.finalize(searchResult, validDeathChest);
					return searchResult;
				}
			}

			Location rightLocation = LocationUtilities.getLocationToRight(searchResult.getLocation());

			// clear replaceable block (grass, flowers, snow) at second chest location
			rightLocation.getBlock().setType(Material.AIR, false);

			// place second chest at right location
			placeChest(validDeathChest, rightLocation, ChestBlockType.LEFT_CHEST);

			// set chest block state (correct left/right orientation so DoubleChestInventory merges to 54 slots)
			setChestBlockState(searchResult.getLocation().getBlock(), Chest.Type.RIGHT);
			setChestBlockState(rightLocation.getBlock(), Chest.Type.LEFT);

			// put remaining items in result after filling chest
			searchResult.setRemainingItems(plugin.chestManager.fill(remainingItems, validDeathChest));

			// finish deployment
			this.finalize(searchResult, validDeathChest);
		}

		// return result
		return searchResult;
	}

}