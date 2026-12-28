# Bedrock Edition: who made what

Apsis contains none of these programs. It downloads them from their makers when you click Set up, and runs them separately.

- Engine: the Rosetta Wine runtime, Mullion and WineGDK from Blockintosh 0.7.0 build 84 (github.com/multision/BedrockOnMacOS). Each part keeps its own licence (AGPL-3.0, LGPL-2.1+, and Apple's licence for the Game Porting Toolkit files in the archive).
- Game downloader: xodus-cli, GPL-3.0 (github.com/flarialmc/xodus, from github.com/xodus-gaming/xodus).
- Version list: GdkLinks, MIT (github.com/MinecraftBedrockArchiver/GdkLinks). It only holds links to Microsoft's servers.
- Minecraft is downloaded from Microsoft with your own licence. Minecraft belongs to Mojang and Microsoft; Apsis isn't connected to them.

The Xbox sign-in in `xbox.js` follows the approach of BedrockOnLinux (github.com/Wyze3306/BedrockOnLinux):

> MIT License. Copyright (c) 2026 BedrockOnLinux contributors
>
> Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:
>
> The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.
>
> THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
