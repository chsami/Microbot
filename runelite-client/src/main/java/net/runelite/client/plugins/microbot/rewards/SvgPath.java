package net.runelite.client.plugins.microbot.rewards;

import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;

final class SvgPath
{
	private SvgPath()
	{
	}

	static Path2D.Float parse(String d)
	{
		List<String> tokens = tokens(d);
		Path2D.Float path = new Path2D.Float();
		int i = 0;
		char command = 'M';
		float x = 0;
		float y = 0;
		while (i < tokens.size())
		{
			String token = tokens.get(i);
			if (Character.isLetter(token.charAt(0)))
			{
				command = token.charAt(0);
				i++;
				if (command == 'Z' || command == 'z')
				{
					path.closePath();
					continue;
				}
			}
			switch (command)
			{
				case 'M':
					x = number(tokens, i++);
					y = number(tokens, i++);
					path.moveTo(x, y);
					command = 'L';
					break;
				case 'L':
					x = number(tokens, i++);
					y = number(tokens, i++);
					path.lineTo(x, y);
					break;
				case 'H':
					x = number(tokens, i++);
					path.lineTo(x, y);
					break;
				case 'V':
					y = number(tokens, i++);
					path.lineTo(x, y);
					break;
				case 'Q':
				{
					float cx = number(tokens, i++);
					float cy = number(tokens, i++);
					x = number(tokens, i++);
					y = number(tokens, i++);
					path.quadTo(cx, cy, x, y);
					break;
				}
				case 'C':
				{
					float c1x = number(tokens, i++);
					float c1y = number(tokens, i++);
					float c2x = number(tokens, i++);
					float c2y = number(tokens, i++);
					x = number(tokens, i++);
					y = number(tokens, i++);
					path.curveTo(c1x, c1y, c2x, c2y, x, y);
					break;
				}
				default:
					throw new IllegalArgumentException("unsupported path command " + command + " in " + d);
			}
		}
		return path;
	}

	private static float number(List<String> tokens, int index)
	{
		return Float.parseFloat(tokens.get(index));
	}

	private static List<String> tokens(String d)
	{
		List<String> tokens = new ArrayList<>();
		StringBuilder number = new StringBuilder();
		for (int i = 0; i < d.length(); i++)
		{
			char c = d.charAt(i);
			if (Character.isLetter(c))
			{
				flush(number, tokens);
				tokens.add(String.valueOf(c));
			}
			else if (c == ' ' || c == ',' || c == '\t' || c == '\n')
			{
				flush(number, tokens);
			}
			else if (c == '-' && number.length() > 0)
			{
				flush(number, tokens);
				number.append(c);
			}
			else
			{
				number.append(c);
			}
		}
		flush(number, tokens);
		return tokens;
	}

	private static void flush(StringBuilder number, List<String> tokens)
	{
		if (number.length() > 0)
		{
			tokens.add(number.toString());
			number.setLength(0);
		}
	}
}
