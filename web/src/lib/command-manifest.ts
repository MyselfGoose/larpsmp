import raw from "./web-commands.json";
import type { CommandSpec, Manifest } from "./command-manifest-core";

export * from "./command-manifest-core";

export const manifest = raw as unknown as Manifest;

export function findCommand(type: string): CommandSpec | null {
  return Object.prototype.hasOwnProperty.call(manifest.commands, type) ? manifest.commands[type]! : null;
}
