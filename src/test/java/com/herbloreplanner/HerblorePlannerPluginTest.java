package com.herbloreplanner;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

/** Run this to launch RuneLite with the plugin loaded (developer mode). */
public class HerblorePlannerPluginTest
{
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(HerblorePlannerPlugin.class);
		RuneLite.main(args);
	}
}
