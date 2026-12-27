/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;

/** Each feature module registers its content here (called before the registers are attached). */
public final class Modules {
    private Modules() {}
    public static void init(IEventBus modBus, ModContainer container) {
        net.indcomplex.world.FitBuild.init();
        net.indcomplex.world.SpawnSites.init();
        net.indcomplex.world.OldNames.init();   // worlds from before the rename
        net.indcomplex.core.Checks.init();
        net.indcomplex.factions.CombRoad.init();
        net.indcomplex.machine.BreakCheck.register();
        net.indcomplex.machine.Machines.init(modBus);
        net.indcomplex.naval.Naval.init(modBus);
        net.indcomplex.arsenal.Arsenal.init(modBus);
        net.indcomplex.heavy.Heavy.init(modBus);
        net.indcomplex.property.Property.init(modBus);
        net.indcomplex.composites.Composites.init(modBus);
        net.indcomplex.regions.Regions.init(modBus);
        net.indcomplex.tank.Tank.init(modBus);
        net.indcomplex.military.Mil.init(modBus);
        net.indcomplex.factions.Factions.init(modBus);
        net.indcomplex.security.Security.init(modBus);
        net.indcomplex.armor.Armor.init(modBus);
        net.indcomplex.casino.Casino.init(modBus);
        net.indcomplex.automation.Automation.init(modBus);
        net.indcomplex.mining.Mining.init(modBus);
        net.indcomplex.defense.Defense.init(modBus);
        net.indcomplex.vehicles.Vehicles.init(modBus);
        net.indcomplex.world.World.init(modBus, container);
        net.indcomplex.cnc.Cnc.init(modBus);
        net.indcomplex.economy.Economy.init(modBus);
        net.indcomplex.printing.Printing.init(modBus);   // after Economy, the order printing was tested with
        net.indcomplex.heists.Heists.init(modBus); // heists: after Economy, the order heists was tested with
        net.indcomplex.drones.Drones.init(modBus);
        net.indcomplex.oil.Oil.init(modBus);
        net.indcomplex.townlife.TownLife.init(modBus); // townlife: last, after Economy, the order it was tested with
        net.indcomplex.news.News.init(modBus);
        net.indcomplex.routines.Routines.init(modBus);
        net.indcomplex.travel.Travel.init(modBus);
        net.indcomplex.law.Law.init(modBus);
        net.indcomplex.traffic.Traffic.init(modBus);
        net.indcomplex.rail.Rail.init(modBus);
        net.indcomplex.rail.Timetable.init(modBus);
        net.indcomplex.vehicles2.Vehicles2.init(modBus);
        net.indcomplex.machine.brand.MachinesPlus.init(modBus);
        net.indcomplex.guide.Guide.init(modBus);
        net.indcomplex.metals.Metals.init(modBus);
        net.indcomplex.stores.Stores.init(modBus);
        net.indcomplex.rules.Rules.init(modBus);
        net.indcomplex.shop.Shop.init(modBus);
        net.indcomplex.arms.Arms.init(modBus);
        net.indcomplex.licensing.Licensing.init(modBus); // gun licensing
        net.indcomplex.business.Business.init(modBus);
        net.indcomplex.people.People.init(modBus);
        net.indcomplex.crime.Crime.init(modBus);
        net.indcomplex.underworld.Underworld.init(modBus);
        net.indcomplex.land.LandallCheck.init();
        net.indcomplex.pharma.Pharma.init(modBus);
        net.indcomplex.vehicles.ParkedCars.init(modBus);
        net.indcomplex.ship.Ship.init(modBus);
        net.indcomplex.energy.parts.EnergyParts.init(modBus);
        net.indcomplex.look.Look.init(modBus);
        net.indcomplex.factions.NewNations.init(modBus);
        net.indcomplex.desert.Desert.init(modBus);
        net.indcomplex.energy.site.PlantSites.init(modBus);
        net.indcomplex.map.MapModule.init(modBus);
        net.indcomplex.factions.Sites6.init(modBus);
        net.indcomplex.power.Power.init(modBus);
        net.indcomplex.aero.Aero.init(modBus);
        net.indcomplex.sentry.Sentry.init(modBus);
        net.indcomplex.garrison.Garrison.init(modBus);
        net.indcomplex.world.TownGlow.init();
        net.indcomplex.world.NoLitter.init();
        net.indcomplex.gear.Backpacks.init();
        net.indcomplex.aviation.Aviation.init(modBus); // 023 air: airports, airline flights, civil aircraft
        net.indcomplex.shipyard.Shipyard.init(modBus);
        net.indcomplex.minegear.MineGear.init(modBus);
        net.indcomplex.kit.Kit.init(modBus);
        net.indcomplex.war.War.init(modBus);
        net.indcomplex.construct.Construct.init(modBus);
        net.indcomplex.economy.ProductLine.init();
        net.indcomplex.report.Reports.init();
        net.indcomplex.space.Space.init(modBus); // rockets and launch sites
        net.indcomplex.npclaunch.NpcSites.init(modBus);
        net.indcomplex.space.Big.init();
        net.indcomplex.space.staff.SpaceStaffModule.init();
        net.indcomplex.company.CompanyModule.init(modBus);
        net.indcomplex.pharmalab.PharmaLab.init(modBus);
        net.indcomplex.haul.Haul.init(modBus);
        net.indcomplex.cargo.Cargo.init(modBus);
        net.indcomplex.hq.HqModule.init(modBus);
        net.indcomplex.space.crew.CrewInit.init(modBus);
        net.indcomplex.fort.FortCheck.init();
        net.indcomplex.factions.Harbor.init();
        net.indcomplex.factions.GroundMend.init();
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> net.indcomplex.fort.FortOrders.tick(e.getServer()));
        net.indcomplex.group.GroupModule.init(modBus);
        net.indcomplex.chain.ChainModule.init(modBus);
        net.indcomplex.chips.Chips.init(modBus);
        net.indcomplex.marine.Marine.init(modBus);
        net.indcomplex.command.Command.init(modBus);
        net.indcomplex.datacenter.DataCenter.init(modBus);
        net.indcomplex.energy.parts.PowerParts.init(modBus);
        net.indcomplex.freight.Freight.init(modBus);
        net.indcomplex.automation.RobotsCheck.init();
        net.indcomplex.karts.Karts.init(modBus);
        net.indcomplex.bigrides.Bigrides.init(modBus);
        net.indcomplex.war.Repair.init(modBus);
        net.indcomplex.tech.Tech.init(modBus);
        net.indcomplex.construct.Halls.init();   // the three ready-made halls in the construction planner
        net.indcomplex.fortify.Fortify.init(modBus);
        net.indcomplex.fixtures.Fixtures.init(modBus);
        net.indcomplex.storage.Storage.init(modBus);
        net.indcomplex.property.LotSwap.init();
        net.indcomplex.factions.EstateClear.init();
        net.indcomplex.property.NationFactory.init();
        net.indcomplex.doors.GarageDoors.init(modBus);
        net.indcomplex.property.PadLots.init();
        net.indcomplex.computer.Computers.init(modBus);
        net.indcomplex.machine.MachineContracts.init(modBus);
        net.indcomplex.turnkey.power.SitePowerModule.init(modBus);
        net.indcomplex.turnkey.install.InstallModule.init(modBus);
        net.indcomplex.turnkey.launch.LaunchModule.init(modBus);
        net.indcomplex.turnkey.milbase.MilBaseBuildModule.init(modBus);   // 043 milbases: selectable-layout military base & defense add-on builder
        net.indcomplex.turnkey.yard.CoastalYardModule.init(modBus);   // 043 coastal yard: buildable player shipyard & naval port on any owned coastline
        // 042 milbase: below
        net.indcomplex.milbase.MilBase.init(modBus);
        net.indcomplex.hq.my.MyModule.init(modBus);
        net.indcomplex.manage.ManageModule.init();
        net.indcomplex.estate.EstateModule.init(modBus);
        net.indcomplex.clients.Clients.init(modBus);   // electronics customers
        net.indcomplex.clients.avionics.Avionics.init(modBus);
        net.indcomplex.moonbase.Moonbase.init(modBus);
        net.indcomplex.space.lab.Lab.init(modBus);   // 040 moonsci: lab machines, scientists, rover survey
        net.indcomplex.moon2.Moon2.init(modBus); // ships, firsts, crew jobs, ice, samples, station (after moontrip and moonbase)
        // 040 moonmis: below
        net.indcomplex.space.science.Science.init(modBus);
        net.indcomplex.rides.Rides.init(modBus);
        net.indcomplex.goods.Goods.init(modBus);   // workholding, drill, shop and home goods, medical gear
        net.indcomplex.satellite.Satellites.init();   // 043
        net.indcomplex.machine.PlateMill.init();
        net.indcomplex.plants.Plants.init(modBus);
        net.indcomplex.venue.Venues.init();
        net.indcomplex.ship.heli.Heli.init(modBus);
        net.indcomplex.progress.Progress.init(modBus);
        net.indcomplex.prog3.Careers.init(modBus);
        net.indcomplex.movers.Movers.init(modBus);
        net.indcomplex.metrology.Metrology.init(modBus);
        net.indcomplex.mill.MillModule.init(modBus);
        net.indcomplex.npcco.NpcCompanies.init(modBus);
        net.indcomplex.area.AreaSites.init();
        net.indcomplex.area.BigLand.init();
        net.indcomplex.living.town.LivingTowns.init();
        net.indcomplex.living.hub.Piers.init();
        net.indcomplex.living.road.LivingRoads.init(); // highways and island roads
        net.indcomplex.cargo.LivingCheck.init();
        // 0362 fencerun: below
        net.indcomplex.fencerun.FenceRun.init(modBus);
        net.indcomplex.world.CombBuild.init();
        net.indcomplex.minemgmt.MineMgmt.init(modBus);
        net.indcomplex.world.TerrainMend.init(); // repair of named places in open country
        net.indcomplex.airdef.AirDef.init(modBus);   // 042: radars, missile battery, control center
        // 043 jets: below
        net.indcomplex.aircombat.AirCombat.init(modBus);   // 043 jets: lock, flares, stealth, parked jets
        net.indcomplex.defense.industry.DefenseIndustry.init(modBus);   // 043 defense_industry: components, machines, plants, crews, bloc twins, contracts
        net.indcomplex.aegis.AegisModule.init(modBus);   // 043 aegis: CEC datalink, BVR radar & missiles, LRASM/JASSM
        net.indcomplex.turnkey.aegis.AegisAshoreModule.init(modBus);   // 043 aegis ashore: buildable coastal defense station
        net.indcomplex.groundpatrol.GroundPatrolModule.init(modBus);   // 043 ground patrol: stationed & patrolling facility vehicles
        net.indcomplex.Links.init(); // stays last
    }
}
